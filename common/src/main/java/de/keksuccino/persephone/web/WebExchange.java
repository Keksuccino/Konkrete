package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.BackgroundTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One single request to one server together with its answer. Can get aborted by every thread at any time, no matter what it is doing right now.
 *
 * <p>Java's HTTP client has no timeout for reading the answer. Its normal timeout ends with the headers on Java 25, but includes the whole answer on newer versions, which would stop
 * long downloads there. So this class never uses it and checks all timeouts by itself: one shared thread looks at every exchange from time to time. Reading only notes when it started to
 * wait for data, so it doesn't get slowed down by that.</p>
 */
final class WebExchange {

    private static final Set<WebExchange> ACTIVE_EXCHANGES = ConcurrentHashMap.newKeySet();
    private static final ScheduledThreadPoolExecutor WATCHDOG = createWatchdog();
    private static final long NOT_WAITING = Long.MIN_VALUE;
    /** Nothing tells the exchange when a progress gets cancelled, so it has to look at it more often. */
    private static final long PROGRESS_CHECK_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(200L);
    private static final long MAX_DISCARDED_BYTES = 16L * 1024L;

    private final WebMethod method;
    private final URI url;
    private final WebLimits limits;
    private final WebOperation operation;
    private final AtomicReference<AbortReason> abortReason = new AtomicReference<>();
    /** Everything that has to get closed together with the exchange, like uploaded files. */
    private final List<Closeable> resources = new CopyOnWriteArrayList<>();
    /** When the headers of the answer have to be there at the latest. Only matters until they are. */
    private volatile long responseEndNanos;
    /** When the server has to send more data at the latest, or {@link #NOT_WAITING} if nobody waits for data right now. Only matters once the headers are there. */
    private volatile long readEndNanos = NOT_WAITING;
    private volatile boolean finished = false;
    /** What the thread of the exchange waits for right now, if it didn't get an answer yet. */
    @Nullable
    private volatile CompletableFuture<?> pendingStep;
    @Nullable
    private volatile InputStream body;
    @Nullable
    private volatile ScheduledFuture<?> nextCheck;

    /**
     * From now on, {@link #abortAll()} also aborts this exchange, so it has to get closed, even if it never gets used.
     */
    WebExchange(@NotNull WebMethod method, @NotNull URI url, @NotNull WebLimits limits, @NotNull WebOperation operation) {
        this.method = method;
        this.url = url;
        this.limits = limits;
        this.operation = operation;
        ACTIVE_EXCHANGES.add(this);
    }

    @NotNull
    private static ScheduledThreadPoolExecutor createWatchdog() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().daemon().name("Persephone-WebWatchdog").factory());
        executor.setRemoveOnCancelPolicy(true);
        // Without this, the thread would stay forever after the first request
        executor.setKeepAliveTime(30L, TimeUnit.SECONDS);
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    static void abortAll() {
        ACTIVE_EXCHANGES.forEach(exchange -> exchange.abort(AbortReason.STOPPED));
    }

    static int getActiveCount() {
        return ACTIVE_EXCHANGES.size();
    }

    // ---------------------------------------- Sending ----------------------------------------

    /**
     * Has to happen right before sending the request.
     *
     * @throws UnsafeUrlException If the URL leads to a local address.
     */
    void requirePublicAddress() throws IOException {
        // Nothing can stop Java from waiting for a slow DNS server, so that happens in another thread
        this.await(BackgroundTask.start("Persephone-WebLookup", () -> {
            LocalAddresses.requirePublic(this.url);
            return true;
        }));
    }

    /**
     * Sends the request and waits until the headers of the answer are there. Only call this once.
     *
     * @return The answer. Its body has to get read with {@link #openBody()}.
     */
    @NotNull
    HttpResponse<InputStream> send(@NotNull HttpClient client, @NotNull HttpRequest request) throws IOException {
        HttpResponse<InputStream> response = this.await(client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()));
        this.body = response.body();
        // Something could have aborted it before it knew the body
        if (this.abortReason.get() != null) throw this.fail(null);
        return response;
    }

    private <T> T await(@NotNull CompletableFuture<T> step) throws IOException {
        this.extendResponseTimeout();
        this.pendingStep = step;
        // Something could have aborted it before it knew the step
        if (this.abortReason.get() != null) step.cancel(true);
        if (this.nextCheck == null) this.check();
        try {
            return step.get();
        } catch (InterruptedException ex) {
            // Waiting removed the mark from the thread, but the code around this has to be able to notice it as well
            Thread.currentThread().interrupt();
            this.abort(AbortReason.INTERRUPTED);
            throw this.fail(ex);
        } catch (ExecutionException ex) {
            throw this.fail(ex.getCause());
        } catch (CancellationException ex) {
            throw this.fail(ex);
        }
    }

    /**
     * Creates the publisher of the body, counts the sent bytes, and makes sure that the timeout for the answer doesn't run out while the body still gets sent.
     */
    @NotNull
    BodyPublisher openUpload(@NotNull WebBody body) throws IOException {
        BodyPublisher publisher = body.createPublisher(this::addResource);
        this.operation.getCounter().setTotal(publisher.contentLength());
        return new BodyPublisher() {

            @Override
            public long contentLength() {
                return publisher.contentLength();
            }

            @Override
            public void subscribe(@NotNull Flow.Subscriber<? super ByteBuffer> subscriber) {
                publisher.subscribe(new UploadSubscriber(subscriber));
            }

        };
    }

    private void addResource(@NotNull Closeable resource) {
        this.resources.add(resource);
        // Ending the exchange could have missed it
        if (this.finished) closeQuietly(resource);
    }

    private final class UploadSubscriber implements Flow.Subscriber<ByteBuffer> {

        private final Flow.Subscriber<? super ByteBuffer> subscriber;
        private long sentBytes = 0L;

        private UploadSubscriber(@NotNull Flow.Subscriber<? super ByteBuffer> subscriber) {
            this.subscriber = subscriber;
        }

        @Override
        public void onSubscribe(@NotNull Flow.Subscription subscription) {
            this.subscriber.onSubscribe(subscription);
        }

        @Override
        public void onNext(@NotNull ByteBuffer data) {
            WebExchange.this.extendResponseTimeout();
            this.sentBytes += data.remaining();
            WebExchange.this.operation.getCounter().setPosition(this.sentBytes);
            this.subscriber.onNext(data);
        }

        @Override
        public void onError(@NotNull Throwable failure) {
            this.subscriber.onError(failure);
        }

        @Override
        public void onComplete() {
            this.subscriber.onComplete();
        }

    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * @return The raw body of the answer. The exchange ends when it got read to the end or closed.
     */
    @NotNull
    InputStream openBody() {
        InputStream in = this.body;
        if (in == null) throw new IllegalStateException("There is no answer yet");
        return new BodyStream(in);
    }

    private final class BodyStream extends InputStream {

        private final InputStream in;

        private BodyStream(@NotNull InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            return (this.read(single, 0, 1) == -1) ? -1 : (single[0] & 0xFF);
        }

        @Override
        public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
            try {
                WebExchange.this.readEndNanos = System.nanoTime() + WebOperation.toNanos(WebExchange.this.limits.readTimeout());
                int read = this.in.read(buffer, offset, length);
                WebExchange.this.readEndNanos = NOT_WAITING;
                if (read == -1) WebExchange.this.finish();
                return read;
            } catch (IOException ex) {
                throw WebExchange.this.fail(ex);
            }
        }

        @Override
        public int available() throws IOException {
            return this.in.available();
        }

        @Override
        public void close() {
            WebExchange.this.close();
        }

    }

    // ---------------------------------------- Ending ----------------------------------------

    /**
     * Ends the exchange without using the answer. If it is small, it still gets read to the end, because only then the next request can use the same connection, which is a lot faster.
     *
     * @param size The size of the body, or -1 if it isn't known.
     */
    void discard(long size) {
        try {
            if ((size >= 0L) && (size <= MAX_DISCARDED_BYTES)) this.openBody().readAllBytes();
        } catch (IOException ignored) {
            // Nobody needs it anyway
        } finally {
            this.close();
        }
    }

    /**
     * Ends the exchange. The connection can only get used again if the body got read to the end.
     */
    void close() {
        this.finish();
        closeQuietly(this.body);
    }

    private void finish() {
        this.finished = true;
        ACTIVE_EXCHANGES.remove(this);
        ScheduledFuture<?> check = this.nextCheck;
        if (check != null) check.cancel(false);
        this.resources.forEach(WebExchange::closeQuietly);
    }

    /**
     * Makes the thread that works with the exchange fail as soon as possible. Never waits for it.
     */
    private void abort(@NotNull AbortReason reason) {
        if (this.finished || !this.abortReason.compareAndSet(null, reason)) return;
        CompletableFuture<?> step = this.pendingStep;
        // Also closes the connection
        if (step != null) step.cancel(true);
        // Maybe nobody uses the exchange anymore, so this can't wait until someone notices the reason
        this.close();
    }

    private static void closeQuietly(@Nullable Closeable resource) {
        if (resource == null) return;
        try {
            // Closing the body never blocks, and wakes up the thread that reads from it
            resource.close();
        } catch (IOException ignored) {
            // Nobody needs it anymore
        }
    }

    /**
     * Ends the exchange.
     *
     * @param cause What went wrong. Doesn't matter if the exchange got aborted.
     * @return The exception to throw. Tells the real reason if the exchange got aborted.
     * @throws CancellationException If the progress got cancelled.
     */
    @NotNull
    private IOException fail(@Nullable Throwable cause) {
        // If the thread got interrupted while reading, only the exception knows about it
        if ((cause instanceof IOException) && (cause.getCause() instanceof InterruptedException)) this.abortReason.compareAndSet(null, AbortReason.INTERRUPTED);
        AbortReason reason = this.abortReason.get();
        this.close();
        if ((reason == null) && (cause instanceof UnsafeUrlException unsafeUrl)) return unsafeUrl;
        String request = this.method + " " + WebUrls.hideSecrets(this.url);
        if (reason == null) return WebFailures.createConnectionException(cause, request);
        return switch (reason) {
            case RESPONSE_TIMEOUT -> new HttpTimeoutException("The server didn't answer in time: " + request);
            case READ_TIMEOUT -> new HttpTimeoutException("The server stopped sending data: " + request);
            case OVERALL_TIMEOUT -> WebFailures.createOverallTimeoutException();
            case STOPPED -> WebFailures.createStoppedException();
            case CANCELLED -> throw new CancellationException("The request got cancelled: " + request);
            case INTERRUPTED -> WebFailures.createInterruptedException();
        };
    }

    // ---------------------------------------- Timeouts ----------------------------------------

    private void extendResponseTimeout() {
        this.responseEndNanos = System.nanoTime() + WebOperation.toNanos(this.limits.responseTimeout());
    }

    /**
     * Checks all timeouts and decides when to do that the next time.
     *
     * <p>If nobody waits for data right now, the next check comes after a full read timeout. A thread that starts to wait in the meantime can't be over the timeout by then. So no timeout gets
     * missed, although reading never tells the thread of the checks anything.</p>
     */
    private void check() {
        if (this.finished) return;
        if ((this.operation.getProgress() != null) && this.operation.getProgress().isCancelRequested()) {
            this.abort(AbortReason.CANCELLED);
            return;
        }
        long delay = WebOperation.toNanos(this.limits.readTimeout());
        boolean answered = this.body != null;
        long waitEnd = answered ? this.readEndNanos : this.responseEndNanos;
        if (!answered || (waitEnd != NOT_WAITING)) {
            long remaining = waitEnd - System.nanoTime();
            if (remaining <= 0L) {
                this.abort(answered ? AbortReason.READ_TIMEOUT : AbortReason.RESPONSE_TIMEOUT);
                return;
            }
            delay = Math.min(delay, remaining);
        }
        long remaining = this.operation.getRemainingNanos();
        if (remaining <= 0L) {
            this.abort(AbortReason.OVERALL_TIMEOUT);
            return;
        }
        delay = Math.min(delay, remaining);
        if (this.operation.getProgress() != null) delay = Math.min(delay, PROGRESS_CHECK_INTERVAL_NANOS);
        ScheduledFuture<?> check = WATCHDOG.schedule(this::check, delay, TimeUnit.NANOSECONDS);
        this.nextCheck = check;
        // Finishing could have missed the new check, which would keep the exchange in the memory until then
        if (this.finished) check.cancel(false);
    }

    private enum AbortReason {
        RESPONSE_TIMEOUT, READ_TIMEOUT, OVERALL_TIMEOUT, STOPPED, CANCELLED, INTERRUPTED
    }

}
