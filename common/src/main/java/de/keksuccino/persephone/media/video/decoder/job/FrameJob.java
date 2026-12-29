package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A frame that gets decoded, split into tasks for the {@link DecoderThreads}. The codec decides which tasks there are, this class takes care of errors, cancelling and the end of the
 * job.<br><br>
 *
 * All fields are guarded by the lock of the threads, except for progress that tasks publish while they run. A task never waits for another one: a task that can't go on gets paused, and
 * the thread looks for something else to do. That way threads can't block each other, no matter how many there are.
 */
public abstract class FrameJob extends DecoderJob {

    @NotNull
    protected final DecoderThreads threads;
    @NotNull
    private final ThreadedDecoder<?> decoder;
    private VideoFrame picture;
    private VideoFrame[] references;
    private int runningTasks;
    private boolean failed;
    private boolean complete;

    protected FrameJob(@NotNull ThreadedDecoder<?> decoder) {
        this.decoder = decoder;
        this.threads = decoder.getThreads();
    }

    /**
     * Sets the job up for a new frame.
     *
     * @param picture The frame that gets decoded. The job takes over one reference to it and gives it back at the end.
     * @param references The frames that the picture needs, with NULL for unused entries. The job takes over one reference to every one of them, and empties the array at the end.
     */
    protected final void begin(@NotNull VideoFrame picture, @Nullable VideoFrame @NotNull [] references) {
        this.picture = picture;
        this.references = references;
        this.runningTasks = 0;
        this.failed = false;
        this.complete = false;
    }

    final boolean isComplete() {
        return this.complete;
    }

    // For the codec. All of these get called with the lock, except for runTask.

    /**
     * If a thread parses this frame right now.
     */
    protected abstract boolean isParsing();

    /**
     * Gives the worker the next step of parsing if there is one that can start now, see {@link #assign}.
     */
    protected abstract boolean pickParsing(@NotNull DecoderWorker worker);

    /**
     * Gives the worker the next step that works with pixels if there is one that can start now, see {@link #assign}.
     */
    protected abstract boolean pickPixels(@NotNull DecoderWorker worker);

    /**
     * Does the work of a task, without the lock. It can throw anything, broken data can cause any exception, like reading outside of an array.
     *
     * @return False if the task can't go on right now, so it has to get paused.
     */
    protected abstract boolean runTask(@NotNull DecoderWorker worker, int task, int index);

    /**
     * Gets called when a task is done and the job didn't fail. Can call {@link #fail()}.
     */
    protected abstract void finishTask(int task, int index);

    /**
     * Gets called when a task has to get paused.
     */
    protected abstract void pauseTask(int task, int index);

    /**
     * If all tasks of the frame are done.
     */
    protected abstract boolean isDone();

    /**
     * Gives everything back that the job has, except for the frames. Afterwards, the job gets used for another frame.
     */
    protected abstract void releaseAll();

    protected final boolean assign(@NotNull DecoderWorker worker, int task, int index) {
        this.runningTasks++;
        worker.assign(this, task, index);
        return true;
    }

    protected final boolean hasFailed() {
        return this.failed;
    }

    protected final boolean hasFailedReference() {
        for (VideoFrame reference : this.references) {
            if ((reference != null) && reference.failed) return true;
        }
        return false;
    }

    /**
     * Gives up on the frame. Frames that wait for it get to know that through {@link VideoFrame#failed}.
     */
    protected final void fail() {
        this.failed = true;
        this.picture.failed = true;
        this.picture.parsed = true;
    }

    @Override
    protected final void run(@NotNull DecoderWorker worker, int task, int index) {
        Throwable error = null;
        boolean finished = true;
        try {
            finished = this.runTask(worker, task, index);
        } catch (Throwable ex) {
            error = ex;
        }
        this.threads.lock.lock();
        try {
            this.runningTasks--;
            if (error != null) {
                // Tasks of a job that already failed or got cancelled can fail because of that, so only the first error counts
                if (!this.failed) this.decoder.reportError(error);
                this.fail();
            } else if (!finished) {
                this.pauseTask(task, index);
            } else if (!this.failed) {
                this.finishTask(task, index);
            }
            // The pixels can be done before the parser finished its last task, so all tasks have to be over
            if ((this.runningTasks == 0) && (this.failed || this.isDone())) this.complete();
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Throws the job away if none of its tasks is running. Otherwise, the last running task does it. Needs the lock.
     */
    protected final void cancel() {
        if (this.complete) return;
        this.fail();
        if (this.runningTasks == 0) this.complete();
    }

    private void complete() {
        this.complete = true;
        this.picture.finishedRows = VideoFrame.ALL_ROWS;
        this.releaseAll();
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
