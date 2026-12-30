package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A frame that gets decoded, split into tasks for the {@link DecoderThreads}. The codec decides which tasks there are, this class takes care of errors, cancelling and the end of the job. The codecs
 * extend {@link TiledFrameJob}, which already has the tasks that all of them need. The {@link de.keksuccino.persephone.media.video.decoder.job package} describes the way of a frame through all
 * classes.<br><br>
 *
 * This happens for every task:
 * <ol>
 *     <li>{@link #pickParsing} or {@link #pickPixels} gives it to a worker with {@link #assign}.</li>
 *     <li>{@link #runTask} does the work, without the lock.</li>
 *     <li>{@link #finishTask} gets called if the task is done, or {@link #pauseTask} if it can't go on yet. After an exception, the frame fails and none of them gets called.</li>
 * </ol>
 * The job is complete when {@link #isDone()} is true or the frame failed, and none of its tasks is running anymore. Then {@link #releaseAll()} gets called, and the decoder uses the job for another
 * frame later.<br><br>
 *
 * <b>{@link #runTask} is the only method that runs without the {@link DecoderThreads#lock lock}.</b> All others that the codec implements get called with it. They only decide and count, and must
 * never work on pixels or wait for something, because that would stop the threads of all videos. The lock also guards all fields of this class. Only progress that tasks publish while they run doesn't
 * need it, because it's volatile or atomic.<br><br>
 *
 * A task never waits for another one: a task that can't go on gets paused, and the thread looks for something else to do. That way threads can't block each other, no matter how many there are.
 */
public abstract class FrameJob {

    /** The part of the expected time that a frame always still needs, as long as it isn't complete. */
    private static final double MIN_REMAINING = 0.1D;

    @NotNull
    protected final DecoderThreads threads;
    @NotNull
    private final ThreadedDecoder<?> decoder;
    private VideoFrame picture;
    private VideoFrame[] references;
    private int runningTasks;
    private boolean failed;
    private boolean complete;
    private boolean outOfMemory;

    // For the WorkPlan. The times are nanoseconds of a single thread.
    private int dataSize;
    private long timestamp;
    private long duration;
    private double expectedNanos;
    /** How long the finished tasks took. */
    private long nanos;

    protected FrameJob(@NotNull ThreadedDecoder<?> decoder) {
        this.decoder = decoder;
        this.threads = decoder.getThreads();
    }

    /**
     * Sets the job up for a new frame. The thread that uses the decoder calls it before it hands the job to the workers with {@link ThreadedDecoder#startJob}, so it doesn't need the lock. If a filter gets left out, the codec
     * has to change {@link VideoFrame#exact} of the picture afterwards.
     *
     * @param picture The frame that gets decoded. The job takes over one reference to it and gives it back at the end.
     * @param references The frames that the picture needs, with NULL for unused entries. The job takes over one reference to every one of them, so the caller has to retain them before. The array
     *                   isn't copied and gets emptied at the end, so it has to belong to the job.
     */
    protected final void begin(@NotNull VideoFrame picture, @Nullable VideoFrame @NotNull [] references) {
        this.picture = picture;
        this.references = references;
        this.runningTasks = 0;
        this.failed = false;
        this.complete = false;
        this.outOfMemory = false;
        picture.exact = true;
        for (VideoFrame reference : references) {
            if ((reference != null) && !reference.exact) picture.exact = false;
        }
    }

    /**
     * Sets everything that the {@link WorkPlan} has to know. Has to get called for every frame before a worker can see it.
     *
     * @param dataSize How many bytes the frame has.
     * @param timestamp The one of the packet.
     * @param duration See {@link DecodingPace#addFrame}.
     * @param expectedNanos How long all tasks together probably take.
     */
    final void startPlanning(int dataSize, long timestamp, long duration, double expectedNanos) {
        this.dataSize = dataSize;
        this.timestamp = timestamp;
        this.duration = duration;
        this.expectedNanos = expectedNanos;
        this.nanos = 0L;
    }

    final long getTimestamp() {
        return this.timestamp;
    }

    /**
     * How long the remaining tasks probably take. Never 0, because there is always something left until the frame {@link #isComplete() is complete}, also if it takes longer than expected. Needs the lock.
     */
    final double getRemainingNanos() {
        return Math.max(this.expectedNanos * MIN_REMAINING, this.expectedNanos - this.nanos);
    }

    /**
     * If the objects of the job can get used for other frames. After a task ran out of memory, that's not the case: when several arrays grow together, only some of them could have the new size, and all later frames would fail.
     */
    final boolean isReusable() {
        return !this.outOfMemory;
    }

    /**
     * If the frame is over, no matter if it got decoded, failed or got cancelled. No task uses the job anymore then, so the decoder can use it for another frame. Needs the lock.
     */
    final boolean isComplete() {
        return this.complete;
    }

    // For the codec. All of these get called with the lock, except for runTask.

    /**
     * If a thread parses this frame right now. As long as no frame of the decoder gets parsed, the workers start with that before they work on more pixels. Gets called with the lock.
     */
    protected abstract boolean isParsing();

    /**
     * Gives the worker the next step of parsing if there is one that can start now. Gets called with the lock, very often and also after the frame failed or is complete. Then it has to return false.
     * Can call {@link #cancel()}.
     *
     * @return The result of {@link #assign}, or false if there is nothing to do right now.
     */
    protected abstract boolean pickParsing(@NotNull DecoderWorker worker);

    /**
     * Gives the worker the next step that works with pixels if there is one that can start now. Gets called with the lock, very often and also after the frame failed or is complete. Then it has to
     * return false. Can call {@link #cancel()}.
     *
     * @return The result of {@link #assign}, or false if there is nothing to do right now.
     */
    protected abstract boolean pickPixels(@NotNull DecoderWorker worker);

    /**
     * Does the work of a task. This is the only method that runs without the lock, and several tasks of the same frame can run at the same time on different threads. It must not wait for other tasks,
     * but return false.<br>
     * It can throw anything, broken data can cause any exception, like reading outside of an array. The frame fails then, and {@link ThreadedDecoder#submit} throws the problem later. When the frame
     * fails for another reason, running tasks don't get stopped. Long ones should check {@link VideoFrame#failed} of their picture from time to time and end early.
     *
     * @param task The kind of task that got passed to {@link #assign}.
     * @param index The part of the picture that got passed to {@link #assign}.
     * @return False if the task can't go on right now, so it has to get paused.
     */
    protected abstract boolean runTask(@NotNull DecoderWorker worker, int task, int index);

    /**
     * Gets called with the lock after {@link #runTask} returned true. If the frame failed in the meantime, it doesn't get called anymore. This is the only place where {@link #fail()} is allowed.
     */
    protected abstract void finishTask(int task, int index);

    /**
     * Gets called with the lock after {@link #runTask} returned false, also if the frame failed in the meantime. The pick methods have to give the task to a worker again once it can go on.
     */
    protected abstract void pauseTask(int task, int index);

    /**
     * If there is nothing left to do for the frame. Gets called with the lock when no task is running. If it never becomes true, the job never ends, and the decoder waits for it forever.
     */
    protected abstract boolean isDone();

    /**
     * Gives everything back that the job has, except for the frames of {@link #begin}. They get released right afterwards. Everything that points to a frame has to become NULL in here, because the
     * job gets used for another frame.<br>
     * Gets called with the lock, exactly once at the end of every frame. That's also the case if the frame failed or got cancelled before its first task, so some things can still be missing.
     * Subclasses of a class that already implements it have to call {@code super.releaseAll()}, otherwise the things of that class never get back.
     */
    protected abstract void releaseAll();

    /**
     * Gives a task of this job to a worker and counts it. Only for the pick methods, with the lock.<br>
     * <b>This is the only allowed way to start a task.</b> {@link DecoderWorker#assign} looks the same, but doesn't count. The job would be complete too early then, and its frames and buffers would
     * get reused while tasks still write into them.
     *
     * @param task The kind of task, any number that the job understands.
     * @param index The part of the picture that the task is about. {@link #runTask}, {@link #finishTask} and {@link #pauseTask} get both numbers.
     * @return Always true, so the pick methods can return it directly.
     */
    protected final boolean assign(@NotNull DecoderWorker worker, int task, int index) {
        this.runningTasks++;
        worker.assign(this, task, index);
        return true;
    }

    /**
     * If the frame can't get decoded anymore, because of an error or because it got cancelled. Needs the lock. Running tasks have to check {@link VideoFrame#failed} of their picture instead.
     */
    protected final boolean hasFailed() {
        return this.failed;
    }

    /**
     * If one of the reference frames failed, so this frame can't get decoded either. Needs the lock.
     */
    protected final boolean hasFailedReference() {
        for (VideoFrame reference : this.references) {
            if ((reference != null) && reference.failed) return true;
        }
        return false;
    }

    /**
     * Gives up on the frame. Frames that wait for it get to know that through {@link VideoFrame#failed}.<br>
     * <b>Only call it in {@link #finishTask}</b>, and everywhere else {@link #cancel()}. This method only marks the frame. The job ends after {@link #finishTask}, once no other task of it is running.
     * Without a running task, nobody would end it, and the decoder would wait for it forever.
     */
    protected final void fail() {
        this.failed = true;
        this.picture.failed = true;
        this.picture.parsed = true;
    }

    /**
     * Runs a task that got started with {@link #assign}. Gets called by the thread that has to do it, without the lock.<br>
     * Never throws anything, not even an error. That would end the thread, and the job would wait forever for the end of the task.
     */
    final void run(@NotNull DecoderWorker worker, int task, int index) {
        Throwable error = null;
        boolean finished = true;
        long start = System.nanoTime();
        try {
            finished = this.runTask(worker, task, index);
        } catch (Throwable ex) {
            error = ex;
            if (ex instanceof OutOfMemoryError) worker.forgetTools();
        }
        long nanos = System.nanoTime() - start;
        this.threads.lockOnWorker();
        try {
            this.runningTasks--;
            this.nanos += nanos;
            if (error == null) error = this.endTask(finished, task, index);
            if (error != null) {
                if (error instanceof OutOfMemoryError) this.outOfMemory = true;
                // Tasks of a job that already failed or got cancelled can fail because of that, so only the first error counts
                if (!this.failed) this.decoder.reportError(error);
                this.fail();
            }
            // The pixels can be done before the parser finished its last task, so all tasks have to be over
            if ((this.runningTasks == 0) && (this.failed || this.isDone())) this.complete();
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * @return What went wrong, or NULL if everything is fine. An exception would end the worker, and nobody would ever end the job.
     */
    @Nullable
    private Throwable endTask(boolean finished, int task, int index) {
        try {
            if (!finished) {
                this.pauseTask(task, index);
            } else if (!this.failed) {
                this.finishTask(task, index);
            }
            return null;
        } catch (Throwable ex) {
            return ex;
        }
    }

    /**
     * Gives up on the frame, from anywhere except for {@link #finishTask}, which has to use {@link #fail()}. Needs the lock. If none of the tasks is running, this ends the job right away. Otherwise,
     * the last running task does it.<br>
     * The job can be complete afterwards, without its frames. So a pick method has to return false right after this call. Does nothing if the job is complete already.
     */
    protected final void cancel() {
        if (this.complete) return;
        this.fail();
        if (this.runningTasks == 0) this.complete();
    }

    /**
     * Ends the job after its last task, needs the lock. The picture counts as finished even if it failed, because others would wait for its rows forever otherwise. That's also why an error in here must not stop the rest.
     */
    private void complete() {
        this.complete = true;
        if (!this.failed) this.decoder.learnCosts(this.dataSize, this.nanos, this.duration);
        this.picture.finishedRows = VideoFrame.ALL_ROWS;
        try {
            this.releaseAll();
        } catch (Throwable ex) {
            this.decoder.reportError(ex);
        }
        for (int i = 0; i < this.references.length; i++) {
            VideoFrame reference = this.references[i];
            this.references[i] = null;
            if (reference != null) reference.release();
        }
        VideoFrame picture = this.picture;
        this.picture = null;
        picture.release();
        this.threads.completed.signalAll();
    }

}
