package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;

/**
 * A picture that waits until it can get returned to the user of the decoder. Normally, it only waits until its frame is decoded. Codecs that have to do something with the picture after that, like
 * adding film grain, can extend this class and give it tasks. The {@link de.keksuccino.persephone.media.video.decoder.job package} describes how that fits together.<br><br>
 *
 * All methods get called with the {@link DecoderThreads#lock lock} of the threads, except for {@link #runTask}. So they must never work on pixels or wait for something.<br><br>
 *
 * The pictures of a decoder leave its queue in the order of the video. Once the first one is {@link #isComplete() complete}, the decoder calls either {@link #toPicture()} or, if it
 * {@link #isFailed() failed}, {@link #cancel()}. Every job gets exactly one of these two calls.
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
     * @param timestamp The one from {@link ThreadedDecoder#submit}.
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
     * If there won't be a picture, because decoding it failed. The decoder only asks this once {@link #isComplete()} is true, and leaves the picture out then.
     */
    protected boolean isFailed() {
        return this.frame.failed;
    }

    /**
     * If the picture can leave the queue, because nothing is left to do or because it failed.<br>
     * <b>It has to become true for every picture, also for failed ones.</b> The decoder only looks at the first picture of the queue, so one that never gets complete blocks all pictures behind it.
     * Subclasses have to return false as long as {@code super.isComplete()} is false, because the frame isn't decoded yet.
     */
    protected boolean isComplete() {
        return this.frame.isFinished();
    }

    /**
     * Gives the worker the next task if there is one that can start now. Without own tasks, there is nothing to override.<br>
     * Overrides call {@link DecoderWorker#assign} with this job and return true. They have to count the running tasks on their own, for {@link #isComplete()} and {@link #cancel()}. The threads also
     * ask pictures whose frame isn't decoded yet, so check {@code super.isComplete()} and {@link #isFailed()} first.
     *
     * @return False if there is nothing to do right now.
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
     * Does the work of a task that got picked before, without the lock. Several tasks can run at the same time. It can throw anything, {@link #finishTask} gets to know that afterwards.
     *
     * @param task The kind of task that {@link #pick} passed to the worker.
     * @param index The part of the picture that {@link #pick} passed to the worker.
     */
    protected void runTask(int task, int index) {
        throw new IllegalStateException("There are no tasks");
    }

    /**
     * Gets called with the lock after every task, also if it threw an exception or the picture got cancelled in the meantime. Overrides have to make sure that the picture fails if a task wasn't
     * successful.
     *
     * @param task The kind of task that {@link #pick} passed to the worker.
     * @param successful False if the task threw an exception.
     */
    protected void finishTask(int task, boolean successful) {
    }

    /**
     * Turns the complete job into the picture for the user of the decoder. The reference that the job has to its frame goes over to the picture. Overrides that return another frame have to release
     * the original one.
     */
    @NotNull
    protected DecodedPicture toPicture() {
        return this.createPicture(this.frame);
    }

    /**
     * Creates the picture for {@link #toPicture()}, with the size, the time and the colors of this job.
     *
     * @param frame The picture takes over one reference to it.
     */
    @NotNull
    protected final DecodedPicture createPicture(@NotNull VideoFrame frame) {
        return new DecodedPicture(frame, this.width, this.height, this.timestamp, this.colors);
    }

    /**
     * Throws the picture away and releases its frame. The decoder calls this for pictures that failed, and for all that wait when it gets reset or closed.<br>
     * That can happen while tasks of the job are still running. Subclasses with tasks have to keep the frame until the last one called {@link #finishTask}, otherwise the memory gets reused while a
     * task still works with it.
     */
    protected void cancel() {
        this.frame.release();
    }

}
