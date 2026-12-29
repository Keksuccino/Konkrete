package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Tells how far a long-running file operation is, for example for a progress bar, and can cancel it. One thread runs the operation, while all others can read
 * the progress or cancel it.
 *
 * <pre>{@code
 * FileTaskProgress progress = new FileTaskProgress();
 * BackgroundTask.start("MyMod-Copy", () -> FileUtils.copy(source, target, FileConflictStrategy.FAIL, null, progress)).whenCompleteAsync((copy, failure) -> {
 *     if (failure instanceof CancellationException) this.showCancelled();
 *     else if (failure != null) this.showFailure(failure);
 * }, ClientExecutor.INSTANCE);
 *
 * // In every frame
 * this.drawProgressBar(progress.getProgress());
 * // When the user clicks on the cancel button
 * progress.requestCancel();
 * }</pre>
 *
 * <ul>
 *     <li>Create it right before the operation, because the estimation of the remaining time starts to count then.</li>
 *     <li>A cancelled operation throws a {@link CancellationException}. That's no {@link java.io.IOException}, so it has to get caught separately. What got
 *     copied, moved or deleted until then usually stays that way, see the documentation of the operation.</li>
 *     <li>A cancelled instance can't get used again, because every other operation with it would stop right away.</li>
 *     <li>One instance can cover multiple operations that run one after another. Each one only adds its size when it starts, so the progress goes back
 *     then.</li>
 * </ul>
 */
public final class FileTaskProgress {

    /** No time estimation happens before this much time passed, because early throughput values are too noisy. */
    private static final long MIN_ESTIMATION_TIME_MS = 750L;

    private final AtomicLong totalBytes = new AtomicLong();
    private final AtomicLong processedBytes = new AtomicLong();
    private final LongSupplier clockMs;
    private final long startTimeMs;
    private volatile boolean cancelRequested = false;

    /**
     * Has to get created right before the operation, because {@link #getEstimatedRemainingMs()} counts the time from here.
     */
    public FileTaskProgress() {
        this(() -> System.nanoTime() / 1_000_000L);
    }

    FileTaskProgress(@NotNull LongSupplier clockMs) {
        this.clockMs = clockMs;
        this.startTimeMs = clockMs.getAsLong();
    }

    /**
     * Adds to the size that has to get processed. <b>Don't call this for operations that already do it</b>, like copying, moving,
     * deleting, zipping, unzipping and everything in the web package. Their size would count twice, and the progress would stop at
     * 50%.
     *
     * <p>Only {@link FileUtils#transfer} and {@link FileUtils#writeStream} don't know their size, and operations of your own have to
     * add it as well. Without a size, the progress stays at 0.</p>
     *
     * @param bytes Negative values count as 0, so an unknown size of -1 does nothing.
     */
    public void addTotalBytes(long bytes) {
        this.totalBytes.addAndGet(Math.max(0L, bytes));
    }

    /**
     * @return The size of all operations that started so far, or 0 if it is unknown.
     */
    public long getTotalBytes() {
        return this.totalBytes.get();
    }

    /**
     * Adds to the bytes that are done. Only for operations of your own, because all methods that take a progress do this on their own.
     *
     * @param bytes Negative values count as 0.
     */
    public void addProcessedBytes(long bytes) {
        this.processedBytes.addAndGet(Math.max(0L, bytes));
    }

    public long getProcessedBytes() {
        return this.processedBytes.get();
    }

    /**
     * @return The progress between 0 and 1. Stays 0 as long as the total size is unknown, and if all files are empty. It can also be 1
     *         shortly before the operation is done, so never use it to find out if it is.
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
     * Makes the running operation stop with a {@link CancellationException} at its next step. Returns right away, so the operation can
     * still run for a moment. This can't get undone, so every later operation with this instance stops as well.
     */
    public void requestCancel() {
        this.cancelRequested = true;
    }

    public boolean isCancelRequested() {
        return this.cancelRequested;
    }

    /**
     * Operations of your own have to call this regularly, for example before every file, otherwise {@link #requestCancel()} doesn't
     * stop them. All methods that take a progress do this on their own.
     *
     * @throws CancellationException If cancelling got requested.
     */
    public void throwIfCancelled() {
        if (this.cancelRequested) throw new CancellationException("The file operation got cancelled");
    }

}
