package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.BackgroundTask;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * The messages that wait to get sent. Not thread-safe, so the connection guards it with its lock.
 */
final class WebSocketQueue {

    private static final Logger LOGGER = LogManager.getLogger();

    private final int maxMessages;
    private final long maxBytes;
    private final long maxTimeNanos;
    private final ArrayDeque<Message> messages = new ArrayDeque<>();
    private long queuedBytes = 0L;
    /** The first message while it gets sent. It can't expire then, because the server could have it already. */
    @Nullable
    private Message sendingMessage;
    /** Prevents a warning for every single rejected message. */
    private boolean warned = false;

    WebSocketQueue(int maxMessages, long maxBytes, @NotNull Duration maxTime) {
        this.maxMessages = maxMessages;
        this.maxBytes = maxBytes;
        this.maxTimeNanos = WebOperation.toNanos(maxTime);
    }

    /**
     * @return FALSE if there is no space for the message.
     */
    boolean add(@NotNull Message message) {
        this.removeExpired();
        if ((this.messages.size() >= this.maxMessages) || ((this.queuedBytes + message.size) > this.maxBytes)) {
            // Most code ignores the result of sending, so this would be hard to find out otherwise
            if (!this.warned) LOGGER.warn("[PERSEPHONE] A WebSocket rejects messages, because there are too many waiting to get sent");
            this.warned = true;
            return false;
        }
        this.messages.addLast(message);
        this.queuedBytes += message.size;
        return true;
    }

    boolean isEmpty() {
        this.removeExpired();
        return this.messages.isEmpty();
    }

    /**
     * @return The message that has to get sent next, or NULL if there is none. Stays in the queue until {@link #finishSending}.
     */
    @Nullable
    Message startSending() {
        this.removeExpired();
        this.sendingMessage = this.messages.peekFirst();
        return this.sendingMessage;
    }

    /**
     * @param sent If this is FALSE, the message gets sent again by the next connection.
     */
    void finishSending(boolean sent) {
        if (sent && (this.sendingMessage != null)) this.queuedBytes -= this.messages.removeFirst().size;
        this.sendingMessage = null;
        if (this.messages.isEmpty()) this.warned = false;
    }

    /**
     * @return All messages that are left.
     */
    @NotNull
    List<Message> clear() {
        List<Message> remaining = List.copyOf(this.messages);
        this.messages.clear();
        this.queuedBytes = 0L;
        this.sendingMessage = null;
        return remaining;
    }

    /**
     * Removes all messages that waited too long, and makes their futures fail. Adding and sending messages already does that by itself. The thread of the connection also calls this before it goes
     * to sleep, because it has to wake up in time for the next message that expires.
     *
     * @return How many nanoseconds are left until the next message has waited too long, or {@link Long#MAX_VALUE} if there is none.
     */
    long removeExpired() {
        long now = System.nanoTime();
        Message oldest;
        while (((oldest = this.messages.peekFirst()) != null) && (oldest != this.sendingMessage)) {
            long remaining = this.maxTimeNanos - (now - oldest.createdNanos);
            if (remaining > 0L) return remaining;
            this.messages.removeFirst();
            this.queuedBytes -= oldest.size;
            oldest.finish(new IOException("There was no connection for too long"));
        }
        return Long.MAX_VALUE;
    }

    static final class Message {

        private final CompletableFuture<Void> sent = new CompletableFuture<>();
        @Nullable
        private final String text;
        private final byte @Nullable [] binary;
        private final long size;
        private final long createdNanos = System.nanoTime();

        private Message(@Nullable String text, byte @Nullable [] binary, long size) {
            this.text = text;
            this.binary = binary;
            this.size = size;
        }

        @NotNull
        static Message text(@NotNull String text) {
            // Never smaller than the real size, and doesn't have to encode the text
            return new Message(text, null, text.length() * 3L);
        }

        @NotNull
        static Message binary(byte @NotNull [] data) {
            return new Message(null, data, data.length);
        }

        /**
         * @return Completes when the message got sent.
         */
        @NotNull
        CompletableFuture<Void> getResult() {
            return this.sent.copy();
        }

        /**
         * Runs the code that waits for the message in another thread, so it can't block the connection and never runs while holding a lock.
         *
         * @param failure NULL if the message got sent.
         */
        void finish(@Nullable IOException failure) {
            BackgroundTask.start("Persephone-WebSocketMessage", () -> (failure == null) ? this.sent.complete(null) : this.sent.completeExceptionally(failure));
        }

        @NotNull
        CompletableFuture<WebSocket> sendWith(@NotNull WebSocket socket) {
            return (this.text != null) ? socket.sendText(this.text, true) : socket.sendBinary(ByteBuffer.wrap(Objects.requireNonNull(this.binary)), true);
        }

    }

}
