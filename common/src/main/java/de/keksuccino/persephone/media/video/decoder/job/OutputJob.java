package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;

/**
 * A picture that gets shown once its frame is decoded. Codecs that have to do something with it after that can extend this class and give it tasks. All methods get called with the lock of
 * the threads, except for {@link #runTask}.
 */
public class OutputJob extends DecoderJob {

    @NotNull
    private final ThreadedDecoder<?> decoder;
    @NotNull
    private final VideoFrame frame;
    protected final int width;
    protected final int height;
    private final long timestamp;
    @NotNull
    private final VideoColors colors;

    /**
     * @param frame The job retains it, the caller keeps its own reference.
     * @param width Size of the visible part in luma pixels.
     */
    public OutputJob(@NotNull ThreadedDecoder<?> decoder, @NotNull VideoFrame frame, int width, int height, long timestamp, @NotNull VideoColors colors) {
        this.decoder = decoder;
        this.frame = frame;
        this.width = width;
        this.height = height;
        this.timestamp = timestamp;
        this.colors = colors;
        frame.retain();
    }

    /**
     * How much memory the pixels of the picture need. Pictures can share their frame, which doesn't matter for this number.
     */
    final long getBytes() {
        long bytes = 0L;
        for (byte[] plane : this.frame.planes) {
            bytes += plane.length;
        }
        return bytes;
    }

    /**
     * If there won't be a picture.
     */
    protected boolean isFailed() {
        return this.frame.failed;
    }

    /**
     * If nothing is left to do.
     */
    protected boolean isComplete() {
        return this.frame.isFinished();
    }

    /**
     * Gives the worker the next task if there is one that can start now.
     */
    protected boolean pick(@NotNull DecoderWorker worker) {
        return false;
    }

    @Override
    protected final void run(@NotNull DecoderWorker worker, int task, int index) {
        Throwable error = null;
        try {
            this.runTask(task, index);
        } catch (Throwable ex) {
            error = ex;
        }
        DecoderThreads threads = this.decoder.getThreads();
        threads.lock.lock();
        try {
            if ((error != null) && !this.isFailed()) this.decoder.reportError(error);
            this.finishTask(task, error == null);
            if (this.isComplete()) threads.completed.signalAll();
        } finally {
            threads.lock.unlock();
        }
    }

    /**
     * Does the work of a task that got picked before, without the lock.
     */
    protected void runTask(int task, int index) {
        throw new IllegalStateException("There are no tasks");
    }

    /**
     * Gets called after every task, also if the picture got cancelled in the meantime.
     *
     * @param successful False if the task threw an exception.
     */
    protected void finishTask(int task, boolean successful) {
    }

    /**
     * Turns the complete job into the picture for the user of the decoder.
     */
    @NotNull
    protected DecodedPicture toPicture() {
        return this.createPicture(this.frame);
    }

    /**
     * @param frame The picture takes over one reference to it.
     */
    @NotNull
    protected final DecodedPicture createPicture(@NotNull VideoFrame frame) {
        return new DecodedPicture(frame, this.width, this.height, this.timestamp, this.colors);
    }

    /**
     * Throws the picture away.
     */
    protected void cancel() {
        this.frame.release();
    }

}
