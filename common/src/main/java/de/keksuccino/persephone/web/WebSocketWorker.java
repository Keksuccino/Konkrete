package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.SerialExecutor;
import de.keksuccino.persephone.web.WebSocketConnection.State;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Keeps one {@link WebSocketConnection} alive: connects, sends everything, looks after the server, and comes back if the connection gets lost.
 *
 * <p>All of that happens in one virtual thread, which sleeps until something changes. All other threads only leave a note for it and wake it up, so they never have to wait.</p>
 */
final class WebSocketWorker {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15L);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(30L);
    /** How long to wait for the server to agree when closing the connection. */
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5L);
    /** A connection has to stay open this long to count as stable. Otherwise, a server that always closes it right away would get asked again without a delay. */
    private static final long STABLE_AFTER_NANOS = TimeUnit.SECONDS.toNanos(10L);
    private static final int MAX_REASON_BYTES = 123;
    /** The game waits this long for all connections when it closes. */
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(1L);
    private static final Set<WebSocketWorker> ACTIVE_WORKERS = ConcurrentHashMap.newKeySet();

    static {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(WebSocketWorker::closeAll, "Persephone-WebSocketShutdown"));
        } catch (IllegalStateException ex) {
            LOGGER.debug("[PERSEPHONE] WebSockets don't get closed anymore, because the game is exiting already", ex);
        }
    }

    private final WebSocketConnection connection;
    private final URI url;
    private final WebSocketConnection.Builder options;
    private final WebSocketListener listener;
    /** Events come from different threads, but the listener has to get them in the right order and never two at the same time. */
    private final SerialExecutor listenerExecutor;
    private final CompletableFuture<Void> ended = new CompletableFuture<>();

    /** Guards everything below. Never gets held while waiting for the network or calling the listener. */
    private final ReentrantLock lock = new ReentrantLock();
    /** Wakes up the thread of the connection. */
    private final Condition changed = this.lock.newCondition();
    private final WebSocketQueue queue;
    private volatile State state = State.CONNECTING;
    private volatile String subprotocol = "";
    @Nullable
    private CloseRequest closeRequest;
    /** Only is NULL until it started. */
    @Nullable
    private BackgroundTask<?> task;

    WebSocketWorker(@NotNull WebSocketConnection connection, @NotNull URI url, @NotNull WebSocketConnection.Builder options) {
        this.connection = connection;
        this.url = url;
        this.options = options;
        this.listener = options.listener;
        this.listenerExecutor = new SerialExecutor(options.executor);
        this.queue = new WebSocketQueue(options.maxQueuedMessages, options.maxQueuedBytes, options.maxQueueTime);
    }

    /**
     * Closes all connections because the game is closing, and gives them a short moment to tell their server.
     */
    private static void closeAll() {
        List<CompletableFuture<Void>> endedWorkers = new ArrayList<>();
        for (WebSocketWorker worker : ACTIVE_WORKERS) {
            worker.close(WebSocketConnection.GOING_AWAY, "");
            endedWorkers.add(worker.ended);
        }
        if (endedWorkers.isEmpty()) return;
        try {
            CompletableFuture.allOf(endedWorkers.toArray(CompletableFuture[]::new)).get(SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException ignored) {
            // The game doesn't wait for slow servers
        }
    }

    // ---------------------------------------- Requests of other threads ----------------------------------------

    @NotNull
    State getState() {
        return this.state;
    }

    @NotNull
    String getSubprotocol() {
        return this.subprotocol;
    }

    @NotNull
    CompletableFuture<Void> send(@NotNull WebSocketQueue.Message message) {
        this.lock.lock();
        try {
            if ((this.closeRequest != null) || (this.state == State.CLOSED)) return CompletableFuture.failedFuture(new IOException("The connection is closed"));
            if (!this.queue.add(message)) return CompletableFuture.failedFuture(new IOException("There are too many messages waiting to get sent"));
            this.changed.signalAll();
            return message.getResult();
        } finally {
            this.lock.unlock();
        }
    }

    void close(int statusCode, @NotNull String reason) {
        this.lock.lock();
        try {
            if ((this.closeRequest != null) || (this.state == State.CLOSED)) return;
            this.closeRequest = new CloseRequest(statusCode, limitReason(reason));
            this.changed.signalAll();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Has to get called after {@link #close(int, String)}, so the listener gets to know the right reason.
     */
    void stop() {
        this.lock.lock();
        try {
            if (this.task != null) this.task.cancel(true);
        } finally {
            this.lock.unlock();
        }
    }

    // ---------------------------------------- Connection thread ----------------------------------------

    void start() {
        ACTIVE_WORKERS.add(this);
        this.lock.lock();
        try {
            this.task = BackgroundTask.start("Persephone-WebSocket", () -> {
                this.run();
                return null;
            });
        } finally {
            this.lock.unlock();
        }
    }

    private void run() {
        try {
            int retries = 0;
            while (true) {
                this.setState(State.CONNECTING);
                WebSocketSession session = new WebSocketSession(this.options.maxMessageSize, this.createReceiver());
                WebSocket socket = this.open(session);
                if (socket != null) {
                    long openedAt = System.nanoTime();
                    this.work(socket, session);
                    if ((System.nanoTime() - openedAt) >= STABLE_AFTER_NANOS) retries = 0;
                }
                // There is no end if the connection got closed before it was there, or if the server didn't react to closing it
                WebSocketSession.End end = session.getEnd();
                Duration delay = ((end != null) && !this.isDone() && this.canReconnect(end)) ? this.options.reconnect.getDelay(retries++, null) : null;
                if (delay == null) {
                    this.finish(end);
                    return;
                }
                this.setState(State.WAITING);
                this.notifyEnd(end, true);
                if (!this.waitForReconnect(delay)) {
                    this.finish(null);
                    return;
                }
            }
        } catch (InterruptedException ex) {
            this.finish(null);
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] A WebSocket connection failed: {}", WebUrls.hideSecrets(this.url), ex);
            this.finish(WebSocketSession.End.failed(ex));
        }
    }

    @NotNull
    private WebSocketSession.Receiver createReceiver() {
        return new WebSocketSession.Receiver() {

            @Override
            public void onText(@NotNull String text, @NotNull Runnable done) {
                WebSocketWorker.this.notifyListener(() -> WebSocketWorker.this.listener.onText(WebSocketWorker.this.connection, text), done);
            }

            @Override
            public void onBinary(byte @NotNull [] data, @NotNull Runnable done) {
                WebSocketWorker.this.notifyListener(() -> WebSocketWorker.this.listener.onBinary(WebSocketWorker.this.connection, data), done);
            }

            @Override
            public void onEnd() {
                WebSocketWorker.this.signal();
            }

        };
    }

    /**
     * @return NULL if there is no connection. The session knows the reason, except if the connection got closed in the meantime.
     */
    @Nullable
    private WebSocket open(@NotNull WebSocketSession session) throws InterruptedException {
        CompletableFuture<WebSocket> future = null;
        WebSocket socket;
        try {
            if (this.options.blocksLocalAddresses) LocalAddresses.requirePublic(this.url);
            WebSocket.Builder builder = WebClient.getHttpClient().newWebSocketBuilder().connectTimeout(CONNECT_TIMEOUT);
            this.options.headers.forEach(header -> builder.header(header.getKey(), header.getValue()));
            if (!this.options.subprotocols.isEmpty()) builder.subprotocols(this.options.subprotocols.getFirst(), this.options.subprotocols.stream().skip(1L).toArray(String[]::new));
            future = builder.buildAsync(this.url, session);
            socket = this.waitForConnection(future);
        } catch (ExecutionException ex) {
            session.end(WebSocketSession.End.failed(ex.getCause()));
            return null;
        } catch (IOException ex) {
            session.end(WebSocketSession.End.failed(ex));
            return null;
        } catch (InterruptedException ex) {
            if (future != null) discard(future);
            throw ex;
        }
        if (socket == null) return null;
        // Everyone who sees the new state also has to see the new subprotocol
        this.subprotocol = socket.getSubprotocol();
        this.setState(State.OPEN);
        this.notifyListener(() -> this.listener.onOpen(this.connection));
        // The first message can only arrive after this, so the listener always gets to know about the connection first
        socket.request(1L);
        return socket;
    }

    /**
     * @return NULL if the connection got closed before it was there.
     */
    @Nullable
    private WebSocket waitForConnection(@NotNull CompletableFuture<WebSocket> future) throws InterruptedException, ExecutionException {
        future.whenComplete((socket, failure) -> this.signal());
        this.lock.lock();
        try {
            while (!future.isDone() && !this.isDone()) {
                this.waitForChange(Long.MAX_VALUE);
            }
        } finally {
            this.lock.unlock();
        }
        if (future.isDone()) return future.get();
        discard(future);
        return null;
    }

    /**
     * Java can't stop connecting, so this closes the connection as soon as it is there.
     */
    private static void discard(@NotNull CompletableFuture<WebSocket> future) {
        future.thenAccept(WebSocket::abort);
    }

    /**
     * Sends messages and pings until the connection ends.
     */
    private void work(@NotNull WebSocket socket, @NotNull WebSocketSession session) throws InterruptedException {
        long pingInterval = WebOperation.toNanos(this.options.pingInterval);
        long pingTimeout = WebOperation.toNanos(this.options.pingTimeout);
        long lastPing = System.nanoTime();
        boolean waitsForAnswer = false;
        try {
            while (session.getEnd() == null) {
                WebSocketQueue.Message message;
                boolean closing;
                this.lock.lock();
                try {
                    if (waitsForAnswer && session.receivedSince(lastPing)) waitsForAnswer = false;
                    long remaining = lastPing + (waitsForAnswer ? pingTimeout : pingInterval) - System.nanoTime();
                    message = this.queue.startSending();
                    // Everything that waits gets sent before closing the connection
                    closing = (message == null) && (this.closeRequest != null);
                    if ((message == null) && !closing && (remaining > 0L)) {
                        // The session could have ended right before this got the lock, and nothing would wake this up then
                        if (session.getEnd() == null) this.waitForChange(remaining);
                        continue;
                    }
                } finally {
                    this.lock.unlock();
                }
                if (message != null) {
                    if (!waitForSend(socket, session, message.sendWith(socket))) return;
                    this.finishSending(true);
                    message.finish(null);
                } else if (closing) {
                    this.closeSocket(socket, session);
                    return;
                } else if (waitsForAnswer) {
                    session.end(WebSocketSession.End.failed(new IOException("The server doesn't answer anymore")));
                    return;
                } else {
                    lastPing = System.nanoTime();
                    waitsForAnswer = true;
                    if (!waitForSend(socket, session, socket.sendPing(ByteBuffer.allocate(0)))) return;
                }
            }
        } finally {
            this.finishSending(false);
            // If the server closed the connection, Java still has to answer, and closes everything after that
            WebSocketSession.End end = session.getEnd();
            if ((end == null) || (end.failure() != null)) socket.abort();
        }
    }

    /**
     * Tells the server that the connection isn't needed anymore, and waits a short time until it agrees.
     */
    private void closeSocket(@NotNull WebSocket socket, @NotNull WebSocketSession session) throws InterruptedException {
        CloseRequest close = Objects.requireNonNull(this.getCloseRequest());
        long endNanos = System.nanoTime() + CLOSE_TIMEOUT.toNanos();
        if (!waitForSend(socket, session, socket.sendClose(close.statusCode, close.reason))) return;
        this.lock.lock();
        try {
            long remaining;
            while ((session.getEnd() == null) && ((remaining = endNanos - System.nanoTime()) > 0L)) {
                this.changed.awaitNanos(remaining);
            }
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * @return FALSE if sending failed, which ends the connection.
     */
    private static boolean waitForSend(@NotNull WebSocket socket, @NotNull WebSocketSession session, @NotNull CompletableFuture<WebSocket> sending) throws InterruptedException {
        try {
            sending.get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (ExecutionException | TimeoutException ex) {
            socket.abort();
            session.end(WebSocketSession.End.failed((ex instanceof ExecutionException) ? ex.getCause() : new IOException("Sending a message took too long")));
            return false;
        }
    }

    private void finishSending(boolean sent) {
        this.lock.lock();
        try {
            this.queue.finishSending(sent);
        } finally {
            this.lock.unlock();
        }
    }

    // ---------------------------------------- Ending ----------------------------------------

    /**
     * @return If the connection got closed and there is nothing left to send.
     */
    private boolean isDone() {
        this.lock.lock();
        try {
            return (this.closeRequest != null) && this.queue.isEmpty();
        } finally {
            this.lock.unlock();
        }
    }

    private boolean canReconnect(@NotNull WebSocketSession.End end) {
        // Trying it again would change nothing about these
        if ((end.failure() instanceof UnsafeUrlException) || (end.failure() instanceof IllegalArgumentException)) return false;
        if (this.options.alwaysReconnects) return true;
        if (end.closeCode() == WebSocketConnection.NORMAL_CLOSURE) return false;
        if (end.failure() instanceof WebSocketHandshakeException handshake) {
            // The server is there but doesn't want this connection, for example because of a wrong login. All other errors can be temporary.
            int status = handshake.getResponse().statusCode();
            return (status < 300) || (status >= 500) || WebStatusException.isTemporary(status);
        }
        return true;
    }

    /**
     * @return FALSE if the connection got closed while waiting.
     */
    private boolean waitForReconnect(@NotNull Duration delay) throws InterruptedException {
        long endNanos = System.nanoTime() + WebOperation.toNanos(delay);
        this.lock.lock();
        try {
            long remaining;
            while (!this.isDone() && ((remaining = endNanos - System.nanoTime()) > 0L)) {
                this.waitForChange(remaining);
            }
            return !this.isDone();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * The connection never comes back after this.
     *
     * @param end Why the last connection ended, or NULL if only this side closed it.
     */
    private void finish(@Nullable WebSocketSession.End end) {
        List<WebSocketQueue.Message> unsentMessages;
        CloseRequest close;
        this.lock.lock();
        try {
            this.state = State.CLOSED;
            unsentMessages = this.queue.clear();
            close = this.closeRequest;
        } finally {
            this.lock.unlock();
        }
        unsentMessages.forEach(message -> message.finish(new IOException("The connection got closed before the message got sent")));
        if ((end != null) && ((end.failure() == null) || (close == null))) {
            this.notifyEnd(end, false);
        } else {
            // Without a request, something else interrupted the thread, which only happens if the game closes
            CloseRequest reason = (close != null) ? close : new CloseRequest(WebSocketConnection.GOING_AWAY, "");
            this.notifyListener(() -> this.listener.onClosed(this.connection, reason.statusCode, reason.reason, false));
        }
        ACTIVE_WORKERS.remove(this);
        this.ended.complete(null);
    }

    private void notifyEnd(@NotNull WebSocketSession.End end, boolean reconnects) {
        Throwable failure = end.failure();
        if (failure != null) {
            this.notifyListener(() -> this.listener.onFailure(this.connection, failure, reconnects));
        } else {
            this.notifyListener(() -> this.listener.onClosed(this.connection, end.closeCode(), end.closeReason(), reconnects));
        }
    }

    // ---------------------------------------- Helpers ----------------------------------------

    /**
     * Has to get called while holding the lock. Can return early.
     */
    private void waitForChange(long maxNanos) throws InterruptedException {
        // Wakes up in time to remove the next message that waited too long
        this.changed.awaitNanos(Math.min(maxNanos, this.queue.removeExpired()));
    }

    @Nullable
    private CloseRequest getCloseRequest() {
        this.lock.lock();
        try {
            return this.closeRequest;
        } finally {
            this.lock.unlock();
        }
    }

    private void setState(@NotNull State state) {
        this.lock.lock();
        try {
            this.state = state;
        } finally {
            this.lock.unlock();
        }
    }

    private void signal() {
        this.lock.lock();
        try {
            this.changed.signalAll();
        } finally {
            this.lock.unlock();
        }
    }

    private void notifyListener(@NotNull Runnable notification) {
        this.notifyListener(notification, () -> {});
    }

    /**
     * @param afterwards Always runs, also if the listener fails.
     */
    private void notifyListener(@NotNull Runnable notification, @NotNull Runnable afterwards) {
        try {
            this.listenerExecutor.execute(() -> {
                try {
                    notification.run();
                } catch (Exception ex) {
                    LOGGER.error("[PERSEPHONE] The listener of a WebSocket failed: {}", WebUrls.hideSecrets(this.url), ex);
                } finally {
                    afterwards.run();
                }
            });
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to run the listener of a WebSocket: {}", WebUrls.hideSecrets(this.url), ex);
            afterwards.run();
        }
    }

    /**
     * The protocol only allows very short reasons.
     */
    @NotNull
    private static String limitReason(@NotNull String reason) {
        // Every character needs at least one byte, so this never cuts off too much
        String limited = reason.substring(0, Math.min(reason.length(), MAX_REASON_BYTES));
        while (limited.getBytes(StandardCharsets.UTF_8).length > MAX_REASON_BYTES) {
            limited = limited.substring(0, limited.offsetByCodePoints(limited.length(), -1));
        }
        return limited;
    }

    private record CloseRequest(int statusCode, @NotNull String reason) {
    }

}
