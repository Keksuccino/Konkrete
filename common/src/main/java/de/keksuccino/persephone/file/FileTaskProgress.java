package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Thread-safe progress of a long-running file operation, measured in processed bytes. One thread runs the operation, while others can
 * read the progress (to show a progress bar, for example) or cancel the operation.<br>
 * Operations add to the values, so one instance can cover multiple operations that run one after another.
 */
public final class FileTaskProgress {

    /** No time estimation happens before this much time passed, because early throughput values are too noisy. */
    private static final long MIN_ESTIMATION_TIME_MS = 750L;

    private final AtomicLong totalBytes = new AtomicLong();
    private final AtomicLong processedBytes = new AtomicLong();
    private final LongSupplier clockMs;
    private final long startTimeMs;
    private volatile boolean cancelRequested = false;

    public FileTaskProgress() {
        this(() -> System.nanoTime() / 1_000_000L);
    }

    FileTaskProgress(@NotNull LongSupplier clockMs) {
        this.clockMs = clockMs;
        this.startTimeMs = clockMs.getAsLong();
    }

    public void addTotalBytes(long bytes) {
        this.totalBytes.addAndGet(Math.max(0L, bytes));
    }

    public long getTotalBytes() {
        return this.totalBytes.get();
    }

    public void addProcessedBytes(long bytes) {
        this.processedBytes.addAndGet(Math.max(0L, bytes));
    }

    public long getProcessedBytes() {
        return this.processedBytes.get();
    }

    /**
     * @return The progress between 0 and 1. Stays 0 as long as the total size is unknown.
     */
    public float getProgress() {
        long total = this.totalBytes.get();
        if (total <= 0L) return 0.0F;
        return (float) Math.min(1.0D, (double) this.processedBytes.get() / (double) total);
    }

    /**
     * Estimates the remaining time based on the average throughput so far.
     *
     * @return The estimated remaining milliseconds, or -1 if there is no reliable estimation yet.
     */
    public long getEstimatedRemainingMs() {
        long elapsed = this.clockMs.getAsLong() - this.startTimeMs;
        long processed = this.processedBytes.get();
        long total = this.totalBytes.get();
        if ((elapsed < MIN_ESTIMATION_TIME_MS) || (processed <= 0L) || (total <= 0L)) return -1L;
        double bytesPerMs = (double) processed / (double) elapsed;
        return (long) Math.ceil((total - Math.min(processed, total)) / bytesPerMs);
    }

    /**
     * Makes the running operation stop with a {@link CancellationException} at its next step.
     */
    public void requestCancel() {
        this.cancelRequested = true;
    }

    public boolean isCancelRequested() {
        return this.cancelRequested;
    }

    /**
     * @throws CancellationException If cancelling got requested.
     */
    public void throwIfCancelled() {
        if (this.cancelRequested) throw new CancellationException("The file operation got cancelled");
    }

}
