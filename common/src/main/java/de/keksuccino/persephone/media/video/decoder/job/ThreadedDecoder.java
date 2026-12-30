package de.keksuccino.persephone.media.video.decoder.job;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Everything about a decoder that doesn't depend on the codec: the frames in the works, the pictures that wait to get returned, and the problems that the worker threads find. The
 * {@link de.keksuccino.persephone.media.video.decoder.job package} describes the way of a frame and the rules about threads.<br><br>
 *
 * The codec reads the headers in {@link #decode}. This has to happen for every frame:
 * <ol>
 *     <li>{@link #checkPendingPictures()} stops data that would need too much memory.</li>
 *     <li>{@link #takeJob()} returns a {@link FrameJob}, or NULL if the decoder got closed. Then there is nothing left to do.</li>
 *     <li>The codec sets up the job, retains the frame for its own reference slots, and creates an {@link OutputPicture} if the frame gets shown, which also retains it.</li>
 *     <li>{@link #startJob} hands the job to the threads, or {@link #discardJob} throws it away if something is wrong with the frame.</li>
 *     <li>{@link #addOutput} adds the picture, if there is one. Never do that before {@link #startJob}: if something goes wrong in between, for example because the memory is full, everybody would wait forever for a picture
 *     whose frame never gets decoded.</li>
 * </ol>
 * All of these methods are only for the thread that uses the decoder. They take the {@link DecoderThreads#lock lock} on their own if they need it.
 *
 * @param <J> The job that decodes a frame of this codec.
 */
public abstract class ThreadedDecoder<J extends FrameJob> implements VideoDecoder {

    /** Far more pictures than any player lets wait. Without a limit, they would need a lot more memory than the few bytes of data that show the same frame again and again. */
    private static final int MAX_PENDING_PICTURES = 1000;
    /**
     * How much memory the pictures can use that nobody picked up yet, in bytes. That's the value that codecs normally pass to the constructor, and above it, {@link #checkPendingPictures()} refuses
     * more frames. It's enough for about 40 pictures in 4K. A few kilobytes of data can contain hundreds of them, for example if they only have a single color.
     */
    protected static final long MAX_PENDING_BYTES = 512L * 1024L * 1024L;

    /** More frames at once keep more threads busy, but every one of them needs several megabytes of memory. */
    static final int MAX_ACTIVE_JOBS = 4;
    /** The {@link #getTimeLeft() time left} of decoders without a frame that has a deadline. */
    static final double NO_DEADLINE = Double.POSITIVE_INFINITY;

    @NotNull
    private final DecoderThreads threads = DecoderThreads.INSTANCE;
    @NotNull
    private final String codecName;
    @NotNull
    private final FramePool<?> framePool;
    private final int maxActiveJobs = Math.min(MAX_ACTIVE_JOBS, 1 + (this.threads.getMaxThreads() + 1) / 2);
    private final long maxPendingBytes;
    @NotNull
    private volatile Degradation degradation = Degradation.NONE;
    private volatile boolean closed;

    // Guarded by the lock of the threads
    /** The frames that get decoded, in decoding order. */
    private final List<J> activeJobs = new ArrayList<>();
    private final ArrayDeque<J> unusedJobs = new ArrayDeque<>();
    /** The pictures that didn't get returned yet, in the order of the video. */
    private final ArrayDeque<OutputPicture> outputs = new ArrayDeque<>();
    @Nullable
    private Throwable error;
    private final FrameCosts costs = new FrameCosts();
    private final DecodingPace pace = new DecodingPace();
    /** How many nanoseconds were left at the time of the last plan until the most urgent frame should be finished. */
    private double timeLeft = NO_DEADLINE;

    /** The timestamp of the packet that gets read right now. Only the thread that uses the decoder needs it. */
    private long currentTimestamp;

    /**
     * Subclasses have to call {@link #start()} at the end of their constructor.
     *
     * @param codecName For the messages of exceptions.
     * @param framePool The pool that all frames of the decoder come from.
     * @param maxPendingBytes How much memory the pictures that didn't get returned yet can use before the decoder refuses more of them.
     */
    protected ThreadedDecoder(@NotNull String codecName, @NotNull FramePool<?> framePool, long maxPendingBytes) {
        this.codecName = codecName;
        this.framePool = framePool;
        this.maxPendingBytes = maxPendingBytes;
    }

    /**
     * Makes the worker threads look for tasks of this decoder. Has to be the last step of the constructor, because the threads can use the decoder right away. From then on, only {@link #close()}
     * removes it from the threads again.
     */
    protected final void start() {
        this.threads.add(this);
    }

    /**
     * Makes this decoder give way to all others, for work that nobody waits for. It only gets a single thread, and only while no normal decoder has anything to do, see
     * {@link DecoderThreads}. Has to get called right after creating the decoder, before the first {@link #submit}. There is no way back.<br>
     * A video that plays can take all the time, so never let anybody wait for the pictures of such a decoder without a limit.
     */
    public final void setBackground() {
        this.threads.setBackground(this);
    }

    // For the codec

    /**
     * Reads a packet and starts the jobs of its frames, see the description of this class. The parameters are the ones of {@link #submit}. Gets called by the thread that uses the decoder, without the
     * lock.
     *
     * @throws VideoFormatException If the packet is broken or not supported. {@link #restart()} gets called then, also after a {@link RuntimeException}.
     */
    protected abstract void decode(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException;

    /**
     * {@inheritDoc}<br><br>
     *
     * Also gets called after a problem in {@link #decode} and when the decoder gets reset, always by the thread that uses the decoder. A job that got taken but not started has to go to {@link #discardJob}.
     */
    @Override
    public abstract void restart();

    /**
     * Creates an empty job. {@link #takeJob()} calls it when there is no used one left, with the lock.
     */
    @NotNull
    protected abstract J createJob();

    @NotNull
    protected final DecoderThreads getThreads() {
        return this.threads;
    }

    @NotNull
    protected final Degradation getDegradation() {
        return this.degradation;
    }

    /**
     * Waits until there is room for another frame, and returns a job for it. It can have been used before and still have the values of an older frame, so everything in it has to get set.
     *
     * @return A job that has to get passed to {@link #startJob} or {@link #discardJob}. NULL if the decoder got closed.
     */
    @Nullable
    protected final J takeJob() {
        this.threads.lock.lock();
        try {
            this.removeCompleteJobs();
            while (!this.closed && (this.activeJobs.size() >= this.maxActiveJobs)) {
                this.threads.completed.awaitUninterruptibly();
                this.removeCompleteJobs();
            }
            if (this.closed) return null;
            J job = this.unusedJobs.pollFirst();
            return (job != null) ? job : this.createJob();
        } finally {
            this.threads.lock.unlock();
        }
    }

    private void removeCompleteJobs() {
        for (int i = 0; i < this.activeJobs.size(); i++) {
            J job = this.activeJobs.get(i);
            if (!job.isComplete()) continue;
            this.activeJobs.remove(i--);
            if (job.isReusable()) this.unusedJobs.addFirst(job);
        }
    }

    /**
     * Hands a job that is completely set up to the worker threads.<br>
     * <b>Don't touch the job or its frames anymore afterwards.</b> The threads can finish it before this method returns, and then its frames go back to the pool. So retain the frame before for
     * everything else that needs it, like the reference slots and the {@link OutputPicture}.
     *
     * @param dataSize How many bytes the data of the frame has. The headers of the packet may count too. It's only for estimating how long the frame takes.
     */
    protected final void startJob(@NotNull J job, int dataSize) {
        this.threads.lock.lock();
        try {
            job.startPlanning(dataSize, this.currentTimestamp, this.pace.addFrame(this.currentTimestamp), this.costs.estimateNanos(dataSize));
            this.activeJobs.add(job);
            this.threads.onFrameStarted(this);
        } finally {
            this.threads.lock.unlock();
        }
        this.threads.signalWork();
    }

    /**
     * Throws a job away that is set up, but didn't get started. Also releases the frames that it took over in {@link FrameJob#begin}. Without that call before, a new job has no picture yet, and this
     * throws a {@link NullPointerException}.
     */
    protected final void discardJob(@NotNull J job) {
        this.threads.lock.lock();
        try {
            job.cancel();
            this.unusedJobs.addFirst(job);
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Adds the next picture of the video. The order of the calls is the order in which the pictures get returned, each of them once its frame is decoded. The output belongs to the decoder afterwards.
     * If the decoder got closed, it gets cancelled right away.
     */
    protected final void addOutput(@NotNull OutputPicture output) {
        this.threads.lock.lock();
        try {
            if (this.closed) {
                output.cancel();
                return;
            }
            this.outputs.addLast(output);
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Throws a picture away that didn't get added with {@link #addOutput}, so its frame gets released.
     */
    protected final void discardOutput(@NotNull OutputPicture output) {
        this.threads.lock.lock();
        try {
            output.cancel();
        } finally {
            this.threads.lock.unlock();
        }
    }

    /**
     * Has to get called before every frame, also before ones that only show an older frame again.
     *
     * @throws VideoFormatException If so many pictures wait to get returned that another one could need too much memory. That's the case from 1000 pictures on, or when they use the memory that got
     *                              passed to the constructor.
     */
    protected final void checkPendingPictures() throws VideoFormatException {
        if (this.hasTooManyPendingPictures()) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, this.codecName + " data has too many pictures");
    }

    private boolean hasTooManyPendingPictures() {
        this.threads.lock.lock();
        try {
            if (this.outputs.size() >= MAX_PENDING_PICTURES) return true;
            long bytes = 0L;
            for (OutputPicture output : this.outputs) {
                bytes += output.getBytes();
            }
            return bytes >= this.maxPendingBytes;
        } finally {
            this.threads.lock.unlock();
        }
    }

    // For the user of the decoder

    @Override
    public final void submit(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
        if (this.closed) return;
        VideoFormatException olderProblem = this.takePendingProblem();
        this.currentTimestamp = timestamp;
        try {
            this.decode(data, offset, size, timestamp);
        } catch (VideoFormatException ex) {
            this.restart();
            // Closing drops frames, so the ones after them can miss their references
            if (!this.closed) throw ex;
        } catch (RuntimeException ex) {
            this.restart();
            if (this.closed) return;
            VideoFormatException wrapped = new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, this.codecName + " data is invalid");
            wrapped.initCause(ex);
            throw wrapped;
        } catch (OutOfMemoryError ex) {
            // The current frame is lost, but the decoder has to stay usable
            this.restart();
            throw ex;
        }
        // Frames that need the broken one fail on their own, so there is no reason to restart because of it. All others are fine, like a key frame that came in the meantime
        if (olderProblem != null) throw olderProblem;
    }

    @Override
    @Nullable
    public final DecodedPicture poll() {
        this.threads.lock.lock();
        try {
            return this.pollLocked();
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Nullable
    private DecodedPicture pollLocked() {
        while (!this.outputs.isEmpty() && this.outputs.peekFirst().isComplete()) {
            OutputPicture output = this.outputs.removeFirst();
            if (!output.isFailed()) return output.toPicture();
            output.cancel();
        }
        return null;
    }

    @Override
    @Nullable
    public final DecodedPicture await(long timeoutMillis) throws InterruptedException {
        long nanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        this.threads.lock.lock();
        try {
            while (true) {
                DecodedPicture picture = this.pollLocked();
                if ((picture != null) || this.outputs.isEmpty() || (nanos <= 0L)) return picture;
                nanos = this.threads.completed.awaitNanos(nanos);
            }
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Override
    public final int getPendingPictures() {
        this.threads.lock.lock();
        try {
            return this.outputs.size();
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Override
    public final void reset() {
        this.restart();
        this.threads.lock.lock();
        try {
            this.cancelAll();
            this.error = null;
        } finally {
            this.threads.lock.unlock();
        }
    }

    private void cancelAll() {
        for (OutputPicture output = this.outputs.pollFirst(); output != null; output = this.outputs.pollFirst()) output.cancel();
        this.cancelJobs();
    }

    private void cancelJobs() {
        for (int i = 0; i < this.activeJobs.size(); i++) this.activeJobs.get(i).cancel();
    }

    @Override
    public final void setDegradation(@NotNull Degradation degradation) {
        this.degradation = degradation;
    }

    @Override
    public final void setPace(long timestamp, double nanosPerUnit, long reserveNanos) {
        boolean moreThreads;
        this.threads.lock.lock();
        try {
            this.pace.set(timestamp, System.nanoTime(), nanosPerUnit, reserveNanos);
            moreThreads = this.threads.updatePlan();
        } finally {
            this.threads.lock.unlock();
        }
        if (moreThreads) this.threads.signalWork();
    }

    @Override
    public final void clearPace() {
        boolean moreThreads;
        this.threads.lock.lock();
        try {
            if (!this.pace.isSet()) return;
            this.pace.clear();
            moreThreads = this.threads.updatePlan();
        } finally {
            this.threads.lock.unlock();
        }
        if (moreThreads) this.threads.signalWork();
    }

    @Override
    public final long estimateNanos(int size, long timestamp) {
        this.threads.lock.lock();
        try {
            return this.threads.estimateNanos(this.costs.estimateNanos(size), this.pace.isSet() ? this.pace.getTimeLeft(timestamp, System.nanoTime()) : NO_DEADLINE);
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Override
    public final double getLoad() {
        return this.threads.getLoad();
    }

    @Override
    public final void close() {
        this.threads.remove(this);
        this.threads.lock.lock();
        try {
            if (this.closed) return;
            this.closed = true;
            this.cancelAll();
            // Wakes up the thread that uses the decoder. The reference frames belong to that thread, they just get garbage collected together with the decoder.
            this.threads.completed.signalAll();
        } finally {
            this.threads.lock.unlock();
        }
        this.framePool.close();
    }

    // For the jobs and threads

    /**
     * Gives the worker the most important task that can start now. Gets called with the lock, and never throws anything, because that would end the worker.
     */
    final boolean pick(@NotNull DecoderWorker worker) {
        try {
            return this.pickTask(worker);
        } catch (Throwable ex) {
            // Nobody knows which job it was, and what it still needs. All frames in the works get lost, and the video goes on at the next key frame
            this.reportError(ex);
            this.cancelJobs();
            return false;
        }
    }

    // Everything that the workers do in here goes through the jobs with an index, because an iterator needs memory, see DecoderThreads.work

    private boolean pickTask(DecoderWorker worker) {
        // Parsing depends on the frame before most of the time, so it can't be split between many threads. It should never wait for a free thread, but one thread is enough.
        if (!this.isParsing() && this.pickParsing(worker)) return true;
        for (int i = 0; i < this.activeJobs.size(); i++) {
            if (this.activeJobs.get(i).pickPixels(worker)) return true;
        }
        return this.pickParsing(worker);
    }

    private boolean isParsing() {
        for (int i = 0; i < this.activeJobs.size(); i++) {
            J job = this.activeJobs.get(i);
            if (!job.isComplete() && job.isParsing()) return true;
        }
        return false;
    }

    private boolean pickParsing(DecoderWorker worker) {
        for (int i = 0; i < this.activeJobs.size(); i++) {
            if (this.activeJobs.get(i).pickParsing(worker)) return true;
        }
        return false;
    }

    /**
     * Adds all frames in the works to the plan of the threads. Gets called with the lock.
     */
    final void addTo(@NotNull WorkPlan plan, long now) {
        this.timeLeft = NO_DEADLINE;
        for (int i = 0; i < this.activeJobs.size(); i++) {
            J job = this.activeJobs.get(i);
            if (job.isComplete()) continue;
            if (this.pace.isSet()) {
                double timeLeft = this.pace.getTimeLeft(job.getTimestamp(), now);
                this.timeLeft = Math.min(this.timeLeft, timeLeft);
                plan.add(job.getRemainingNanos(), timeLeft);
            } else {
                plan.addUrgent(job.getRemainingNanos());
            }
        }
    }

    /**
     * How urgent the frames in the works were when they got added to the plan the last time, for comparing it with other decoders. Needs the lock.
     *
     * @return {@link #NO_DEADLINE} if there are none, or if they are needed as soon as possible. A video that plays comes before such decoders.
     */
    final double getTimeLeft() {
        return this.timeLeft;
    }

    /**
     * Gets called with the lock when a frame is decoded.
     *
     * @param nanos How long all of its tasks took together.
     * @param duration See {@link DecodingPace#addFrame}.
     */
    final void learnCosts(int dataSize, long nanos, long duration) {
        this.costs.learn(dataSize, nanos);
        if (duration >= 0L) this.costs.addPacedFrame(nanos, duration);
    }

    /**
     * If there is a frame that isn't finished yet. Finished ones don't count, although they stay in the list until the next one gets started. Needs the lock.
     */
    final boolean isBusy() {
        for (J job : this.activeJobs) {
            if (!job.isComplete()) return true;
        }
        return false;
    }

    /**
     * If the decoder knows when its pictures are needed, see {@link #setPace}. Needs the lock.
     */
    final boolean hasPace() {
        return this.pace.isSet();
    }

    /**
     * How many threads the video needs all the time on average, or 0 if it doesn't play. Needs the lock.
     */
    final double getNeededThreads() {
        return this.pace.isSet() ? (this.costs.getLoad() / this.pace.getNanosPerUnit()) : 0.0D;
    }

    /**
     * Remembers the first problem of a worker thread. The thread that uses the decoder gets it with the next data.
     */
    final void reportError(@NotNull Throwable error) {
        this.threads.lock.lock();
        try {
            if (this.error == null) this.error = error;
        } finally {
            this.threads.lock.unlock();
        }
    }

    @Nullable
    private VideoFormatException takePendingProblem() {
        Throwable error;
        this.threads.lock.lock();
        try {
            error = this.error;
            this.error = null;
        } finally {
            this.threads.lock.unlock();
        }
        if (error == null) return null;
        VideoFormatException exception = new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, this.codecName + " frame is broken");
        exception.initCause(error);
        return exception;
    }

}
