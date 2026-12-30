package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;

/**
 * A decoder whose tasks only run some code of a test.
 */
final class TestDecoder extends ThreadedDecoder<TestDecoder.TestJob> {

    private final FramePool<VideoFrame> pool;

    TestDecoder() {
        this(new FramePool<>(VideoFrame::new, 16));
    }

    private TestDecoder(@NotNull FramePool<VideoFrame> pool) {
        super("Test", pool, MAX_PENDING_BYTES);
        this.pool = pool;
        this.start();
    }

    /** Starts a frame with some tasks that can all run at the same time. */
    void start(int tasks, @NotNull Consumer<DecoderWorker> action) {
        this.start(tasks, null, action);
    }

    /**
     * @param failure Where the frame runs out of memory, NULL if it works.
     * @return The job of the frame, only for comparing it.
     */
    @NotNull
    TestJob start(int tasks, @Nullable Failure failure, @NotNull Consumer<DecoderWorker> action) {
        TestJob job = this.takeJob();
        job.begin(this.pool.acquire(16, 16, PixelFormat.YUV_420_8), new VideoFrame[0]);
        job.action = action;
        job.tasks = tasks;
        job.nextTask = 0;
        job.doneTasks = 0;
        job.failure = failure;
        this.startJob(job, 1000);
        return job;
    }

    @Override
    protected void decode(byte @NotNull [] data, int offset, int size, long timestamp) {
    }

    @Override
    public void restart() {
    }

    @Override
    @NotNull
    protected TestJob createJob() {
        return new TestJob(this);
    }

    /** The places where a job can fail. */
    enum Failure {

        PICK,
        RUN,
        FINISH,
        RELEASE

    }

    static final class TestJob extends FrameJob {

        private Consumer<DecoderWorker> action;
        private int tasks;
        private int nextTask;
        private int doneTasks;
        private Failure failure;

        private TestJob(@NotNull TestDecoder decoder) {
            super(decoder);
        }

        private void failAt(Failure place) {
            if (this.failure != place) return;
            this.failure = null;
            throw new OutOfMemoryError("test");
        }

        @Override
        protected boolean isParsing() {
            return false;
        }

        @Override
        protected boolean pickParsing(@NotNull DecoderWorker worker) {
            return false;
        }

        @Override
        protected boolean pickPixels(@NotNull DecoderWorker worker) {
            if (this.hasFailed() || (this.nextTask >= this.tasks)) return false;
            this.failAt(Failure.PICK);
            return this.assign(worker, 0, this.nextTask++);
        }

        @Override
        protected boolean runTask(@NotNull DecoderWorker worker, int task, int index) {
            this.action.accept(worker);
            this.failAt(Failure.RUN);
            return true;
        }

        @Override
        protected void finishTask(int task, int index) {
            this.failAt(Failure.FINISH);
            this.doneTasks++;
        }

        @Override
        protected void pauseTask(int task, int index) {
        }

        @Override
        protected boolean isDone() {
            return this.doneTasks == this.tasks;
        }

        @Override
        protected void releaseAll() {
            this.failAt(Failure.RELEASE);
        }

    }

}
