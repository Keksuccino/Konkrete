package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileTaskProgress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Everything from the first request to the last retry shares one operation, no matter how many redirects, mirrors and broken connections there are in between.
 * It knows when to give up: because of the overall timeout, because the progress got cancelled, because all requests got stopped, or because the thread got interrupted.
 */
final class WebOperation {

    private static final long PROGRESS_CHECK_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(200L);

    /** Every operation remembers the signal it started with, so operations that start after stopping all other ones still work. */
    private static volatile CountDownLatch currentStopSignal = new CountDownLatch(1);
    private static volatile boolean shutDown = false;

    private final CountDownLatch stopSignal = currentStopSignal;
    private final boolean hasDeadline;
    private final long endNanos;
    @Nullable
    private final FileTaskProgress progress;
    private final ProgressCounter counter;

    /**
     * @param timeout NULL if there is no limit.
     */
    WebOperation(@Nullable Duration timeout, @Nullable FileTaskProgress progress) {
        this.hasDeadline = timeout != null;
        this.endNanos = System.nanoTime() + ((timeout != null) ? toNanos(timeout) : 0L);
        this.progress = progress;
        this.counter = new ProgressCounter(progress);
    }

    // ---------------------------------------- Stopping ----------------------------------------

    static void stopAll() {
        CountDownLatch signal = currentStopSignal;
        currentStopSignal = new CountDownLatch(1);
        signal.countDown();
    }

    /**
     * Stops all operations and never allows new ones again.
     */
    static void shutDown() {
        shutDown = true;
        stopAll();
    }

    static boolean isShutDown() {
        return shutDown;
    }

    // ---------------------------------------- Status ----------------------------------------

    /**
     * Has to get called between all steps that can't get stopped in another way.
     *
     * @throws IOException If the operation has to stop.
     * @throws CancellationException If the progress got cancelled.
     */
    void requireActive() throws IOException {
        if (shutDown || (this.stopSignal.getCount() == 0L)) throw WebFailures.createStoppedException();
        if (this.progress != null) this.progress.throwIfCancelled();
        if (Thread.currentThread().isInterrupted()) throw WebFailures.createInterruptedException();
        if (this.getRemainingNanos() <= 0L) throw WebFailures.createOverallTimeoutException();
    }

    /**
     * @return {@link Long#MAX_VALUE} if there is no limit.
     */
    long getRemainingNanos() {
        return this.hasDeadline ? (this.endNanos - System.nanoTime()) : Long.MAX_VALUE;
    }

    /**
     * @return If there is still time left after waiting for this long.
     */
    boolean allowsDelay(@NotNull Duration delay) {
        return toNanos(delay) < this.getRemainingNanos();
    }

    @Nullable
    FileTaskProgress getProgress() {
        return this.progress;
    }

    @NotNull
    ProgressCounter getCounter() {
        return this.counter;
    }

    /**
     * Waits before trying something again.
     *
     * @see #requireActive()
     */
    void sleep(@NotNull Duration delay) throws IOException {
        long wakeUpNanos = System.nanoTime() + toNanos(delay);
        while (true) {
            this.requireActive();
            long remaining = wakeUpNanos - System.nanoTime();
            if (remaining <= 0L) return;
            // Nothing tells the operation when a progress gets cancelled, so it has to look at it from time to time
            if (this.progress != null) remaining = Math.min(remaining, PROGRESS_CHECK_INTERVAL_NANOS);
            try {
                this.stopSignal.await(remaining, TimeUnit.NANOSECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * @return A stream that fails as soon as the operation has to stop. For reading files, because that can take long but nothing else could stop it.
     */
    @NotNull
    InputStream watch(@NotNull InputStream in) {
        return new FilterInputStream(in) {

            @Override
            public int read() throws IOException {
                WebOperation.this.requireActive();
                return super.read();
            }

            @Override
            public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
                WebOperation.this.requireActive();
                return super.read(buffer, offset, length);
            }

        };
    }

    /**
     * Unlike {@link Duration#toNanos()}, this also works with extremely long durations.
     */
    static long toNanos(@NotNull Duration duration) {
        // Adding the biggest possible number to the current time would still work, but only as long as nothing else gets added
        return Math.min(TimeUnit.NANOSECONDS.convert(duration), Long.MAX_VALUE / 4L);
    }

}
