package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * The receiving side of one single connection to the server. Every reconnect gets a new session, so late events of an old one can't change anything.
 *
 * <p>Java only delivers as much as this asks for with {@link WebSocket#request(long)}. While the listener is too slow, this stops asking, so the server has to wait.</p>
 */
final class WebSocketSession implements WebSocket.Listener {

    /** Servers have an own code for messages that are too big, but Java doesn't let clients use it. */
    private static final int POLICY_VIOLATION = 1008;
    /** Servers never send this. Java uses it if the connection ended without anyone closing it. */
    private static final int CONNECTION_LOST = 1006;
    /** Receiving pauses when the messages the listener didn't handle yet are bigger than this. */
    private static final long MAX_UNHANDLED_SIZE = 2L * 1024L * 1024L;
    private static final int MAX_UNHANDLED_MESSAGES = 256;

    private final int maxMessageSize;
    private final Receiver receiver;
    private volatile long lastReceivedNanos = System.nanoTime();
    /** If a message gets handed over right now. Depending on the executor, that includes the time the listener needs for it. */
    private volatile boolean delivering = false;
    /** Text and binary messages can arrive in multiple pieces, but never at the same time. */
    private StringBuilder text = new StringBuilder();
    private ByteArrayOutputStream binary = new ByteArrayOutputStream();

    // Everything below is guarded by this object
    @Nullable
    private End end;
    private int unhandledMessages = 0;
    private long unhandledSize = 0L;
    private boolean paused = false;

    WebSocketSession(int maxMessageSize, @NotNull Receiver receiver) {
        this.maxMessageSize = maxMessageSize;
        this.receiver = receiver;
    }

    // ---------------------------------------- Status ----------------------------------------

    /**
     * @return Why the session ended, or NULL if it didn't.
     */
    @Nullable
    synchronized End getEnd() {
        return this.end;
    }

    /**
     * Only the first reason counts.
     */
    void end(@NotNull End end) {
        synchronized (this) {
            if (this.end != null) return;
            this.end = end;
        }
        this.receiver.onEnd();
    }

    /**
     * @return If something arrived since this time. Also is TRUE if nothing can arrive right now because the listener is too slow, since that says nothing about the server.
     */
    synchronized boolean receivedSince(long timeNanos) {
        return this.paused || this.delivering || ((this.lastReceivedNanos - timeNanos) > 0L);
    }

    // ---------------------------------------- Receiving ----------------------------------------

    @Override
    public void onOpen(@NotNull WebSocket webSocket) {
        // The normal implementation already asks for the first message here, but the listener has to know about the connection first
    }

    @Override
    public CompletionStage<?> onText(@NotNull WebSocket webSocket, @NotNull CharSequence data, boolean last) {
        if (this.isTooBig(webSocket, (long) this.text.length() + data.length())) return null;
        this.text.append(data);
        if (last) {
            String message = this.text.toString();
            this.text = new StringBuilder();
            // Java needs up to two bytes per character
            long size = message.length() * 2L;
            if (!this.deliver(webSocket, size, done -> this.receiver.onText(message, done))) return null;
        }
        this.requestNext(webSocket);
        return null;
    }

    @Override
    public CompletionStage<?> onBinary(@NotNull WebSocket webSocket, @NotNull ByteBuffer data, boolean last) {
        if (this.isTooBig(webSocket, (long) this.binary.size() + data.remaining())) return null;
        byte[] piece = new byte[data.remaining()];
        data.get(piece);
        this.binary.writeBytes(piece);
        if (last) {
            byte[] message = this.binary.toByteArray();
            this.binary = new ByteArrayOutputStream();
            if (!this.deliver(webSocket, message.length, done -> this.receiver.onBinary(message, done))) return null;
        }
        this.requestNext(webSocket);
        return null;
    }

    @Override
    public CompletionStage<?> onPing(@NotNull WebSocket webSocket, @NotNull ByteBuffer message) {
        // Java already answers it
        this.requestNext(webSocket);
        return null;
    }

    @Override
    public CompletionStage<?> onPong(@NotNull WebSocket webSocket, @NotNull ByteBuffer message) {
        this.requestNext(webSocket);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(@NotNull WebSocket webSocket, int statusCode, @NotNull String reason) {
        this.end((statusCode == CONNECTION_LOST) ? End.failed(new IOException("The connection got lost")) : new End(statusCode, reason, null));
        // Java answers with the same code
        return null;
    }

    @Override
    public void onError(@NotNull WebSocket webSocket, @NotNull Throwable error) {
        this.end(End.failed(error));
    }

    private void requestNext(@NotNull WebSocket webSocket) {
        this.lastReceivedNanos = System.nanoTime();
        webSocket.request(1L);
    }

    private boolean isTooBig(@NotNull WebSocket webSocket, long size) {
        if (size <= this.maxMessageSize) return false;
        webSocket.sendClose(POLICY_VIOLATION, "Message too big").whenComplete((result, failure) -> webSocket.abort());
        this.end(End.failed(new IOException("The server sent a message that is bigger than allowed")));
        return true;
    }

    // ---------------------------------------- Delivering ----------------------------------------

    /**
     * @param delivery Gets the task that has to run after the listener handled the message.
     * @return FALSE if receiving has to pause until the listener handled enough messages, or if the session is over.
     */
    private boolean deliver(@NotNull WebSocket webSocket, long size, @NotNull Consumer<Runnable> delivery) {
        boolean canContinue;
        synchronized (this) {
            // The listener knows already that the connection is gone
            if (this.end != null) return false;
            this.unhandledMessages++;
            this.unhandledSize += size;
            this.paused = !this.canReceiveMore();
            canContinue = !this.paused;
        }
        this.delivering = true;
        try {
            delivery.accept(() -> this.finishDelivery(webSocket, size));
        } finally {
            this.lastReceivedNanos = System.nanoTime();
            this.delivering = false;
        }
        return canContinue;
    }

    private void finishDelivery(@NotNull WebSocket webSocket, long size) {
        synchronized (this) {
            this.unhandledMessages--;
            this.unhandledSize -= size;
            if (!this.paused || !this.canReceiveMore()) return;
            this.paused = false;
            this.lastReceivedNanos = System.nanoTime();
        }
        webSocket.request(1L);
    }

    private boolean canReceiveMore() {
        return (this.unhandledMessages < MAX_UNHANDLED_MESSAGES) && (this.unhandledSize < MAX_UNHANDLED_SIZE);
    }

    /**
     * @param closeCode -1 if nobody closed the connection on purpose.
     * @param failure NULL if someone closed the connection on purpose.
     */
    record End(int closeCode, @NotNull String closeReason, @Nullable Throwable failure) {

        @NotNull
        static End failed(@NotNull Throwable failure) {
            return new End(-1, "", failure);
        }

    }

    interface Receiver {

        /**
         * @param done Has to run after the listener handled the message.
         */
        void onText(@NotNull String text, @NotNull Runnable done);

        /**
         * @param done Has to run after the listener handled the message.
         */
        void onBinary(byte @NotNull [] data, @NotNull Runnable done);

        void onEnd();

    }

}
