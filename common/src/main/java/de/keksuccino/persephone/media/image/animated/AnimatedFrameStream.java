package de.keksuccino.persephone.media.image.animated;

import de.keksuccino.persephone.media.image.ImageSourceChangedException;
import de.keksuccino.persephone.threading.DaemonThreads;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Decodes the frames of an image in the background while it plays, and always has the next few ones ready. {@link de.keksuccino.persephone.rendering.texture.ImageTexture} already does everything
 * with it that is needed to show an image, so this is only for code that renders images in its own way.
 *
 * <pre>{@code
 * AnimatedFrameStream stream = new AnimatedFrameStream(image, image.getNumPlays(), name);
 * stream.start();
 *
 * // In every frame of the game, as soon as the visible frame was there for its whole delay
 * AnimatedFrameUpdate update = stream.poll();
 * if (update != null) {
 *     if (!update.isContentUnchanged()) upload(update);
 *     showFor(update.getDelayNanos());
 *     stream.recycle(update);
 * }
 *
 * // When it's not needed anymore
 * stream.close();
 * }</pre>
 *
 * <ul>
 *     <li>The stream has no clock. The caller has to wait for the delay of a frame before it asks for the next one.</li>
 *     <li>Every {@link AnimatedFrameUpdate} only has the pixels that changed. So all of them have to get drawn onto the same texture, in the order they came in. The only exception is described at
 *     {@link AnimatedFrameUpdate#replacesCanvas(int, int)}.</li>
 *     <li>Every update has to go to {@link #recycle}. Otherwise, its native memory never gets freed.</li>
 *     <li>Without {@link #close()}, the file of the image and the memory of the stream stay in use.</li>
 *     <li>If nobody asks for frames for 10 seconds, everything that isn't really needed gets freed. The next update is a complete frame then, and a few frames get skipped. If nobody got a frame yet,
 *     it starts at the first one instead. {@link #markActive()} prevents this.</li>
 *     <li>Only one thread is allowed to use the stream. {@link #closeSource()} works in every thread, and {@link #start()} can also get called by the thread that creates the stream.</li>
 * </ul>
 *
 * <p>Frames get decoded again for every play instead of keeping them. So an animation only needs memory for one canvas, its first frame and a few updates, no matter how many frames it has. The first
 * frame stays in the memory, so starting again can show it right away.</p>
 */
public final class AnimatedFrameStream implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Shortest time a frame stays visible. Shorter delays (including 0, which means "as fast as possible") would mostly waste uploads of frames nobody sees. */
    public static final long MIN_FRAME_DELAY_NANOS = 10_000_000L;
    /** The stream keeps at least this many frames ready, so short hiccups of the decoding thread don't stall playback. */
    static final int MIN_QUEUED_UPDATES = 2;
    static final int MAX_QUEUED_UPDATES = 6;
    /** Ready frames should cover this much playback time, so fast animations still play at full speed when the game renders slower than the animation. */
    private static final long QUEUED_PLAYBACK_NANOS = 80_000_000L;
    /** Ready frames of big canvases get limited to about this many bytes, as if every update covered the whole canvas, but never to fewer than {@link #MIN_QUEUED_UPDATES}. */
    private static final long QUEUED_BYTES_LIMIT = 16L * 1024L * 1024L;
    /** Streams that don't get polled for this long free their ready frames and pooled buffers. */
    static final long INACTIVITY_TIMEOUT_NANOS = 10_000_000_000L;

    private final AnimatedImage image;
    private final String sourceName;
    private final int plays;
    private final ScheduledExecutorService executor;
    private final LongSupplier nanoClock;
    private final int targetQueuedUpdates;
    private final int canvasBytes;

    private final Object lock = new Object();
    // Guarded by the lock
    private final ArrayDeque<AnimatedFrameUpdate> readyUpdates = new ArrayDeque<>();
    private final ArrayDeque<ByteBuffer> freeBuffers = new ArrayDeque<>();
    /** Increases whenever ready updates get dropped, so updates of a task that started before can't get queued anymore. */
    private long generation;
    private boolean taskScheduled;
    private boolean trimCheckScheduled;
    private boolean restartPending;
    /** If the consumer got the stored first frame from {@link #restart()}, so decoding continues after it instead of delivering it again. */
    private boolean restartAfterFirstFrame;
    /** If the consumer got a frame since the stream started or restarted. */
    private boolean frameDelivered;
    private boolean fullCanvasPending;
    private boolean productionFinished;
    @Nullable
    private Throwable failure;
    private boolean closed;
    /** Set once the source got closed before the stream failed, so failing reads of a task that runs right now are no errors. Only gets written while holding the lock. */
    private volatile boolean sourceClosed;
    /** The whole canvas right after the first frame. Shared by all updates of the first frame, never pooled. */
    @Nullable
    private ByteBuffer firstFrame;
    private volatile long lastActiveNanos;
    /** Set when decoding stopped, like because nobody polled for a while, so the next sign of activity checks if decoding has to start again. */
    private volatile boolean waitingForActivity;

    // Only used by the decoding task
    @Nullable
    private AnimatedFrameDecoder decoder;
    @Nullable
    private AnimatedFrameCompositor compositor;
    private int nextFrameIndex;
    private int nextPlay;
    private int playableFrameCount;

    /**
     * Creates a stream that doesn't decode anything yet, see {@link #start()}.
     *
     * @param image Belongs to the stream from now on, which closes it.
     * @param plays How often the animation plays, usually {@link AnimatedImage#getNumPlays()}. {@link AnimatedImage#INFINITE_PLAYS} for one that never ends.
     * @param sourceName Only for log messages.
     */
    public AnimatedFrameStream(@NotNull AnimatedImage image, int plays, @NotNull String sourceName) {
        this(image, plays, sourceName, (image.getFrameCount() > 1) ? DecoderPools.ANIMATIONS : DecoderPools.STILL_IMAGES, System::nanoTime);
    }

    @ApiStatus.Internal
    public AnimatedFrameStream(@NotNull AnimatedImage image, int plays, @NotNull String sourceName, @NotNull ScheduledExecutorService executor, @NotNull LongSupplier nanoClock) {
        this.image = image;
        this.plays = image.isAnimated() ? plays : 1;
        this.sourceName = sourceName;
        this.executor = executor;
        this.nanoClock = nanoClock;
        this.canvasBytes = image.getWidth() * image.getHeight() * 4;
        this.playableFrameCount = image.getFrameCount();
        this.targetQueuedUpdates = resolveTargetQueuedUpdates(image, this.canvasBytes);
        this.lastActiveNanos = nanoClock.getAsLong();
    }

    public int getWidth() {
        return this.image.getWidth();
    }

    public int getHeight() {
        return this.image.getHeight();
    }

    /**
     * Starts decoding the first frames, so they are ready when someone needs them. Without this, only the first {@link #poll()} starts it. Calling it again changes nothing.
     *
     * <p>The thread that creates the stream can call this, before another thread starts to use the stream.</p>
     */
    public void start() {
        synchronized (this.lock) {
            this.scheduleTaskLocked();
        }
    }

    /**
     * Takes the next frame. Call this when the visible frame was there for its whole {@link AnimatedFrameUpdate#getDelayNanos()}. Never waits for the decoder.
     *
     * @return Has to go to {@link #recycle} after using it. NULL if the next frame isn't ready yet, so the visible one has to stay a bit longer, or if there is none anymore, see
     * {@link #isFinished()} and {@link #hasFailed()}.
     */
    @Nullable
    public AnimatedFrameUpdate poll() {
        this.lastActiveNanos = this.nanoClock.getAsLong();
        synchronized (this.lock) {
            AnimatedFrameUpdate update = this.readyUpdates.pollFirst();
            if (update != null) this.frameDelivered = true;
            this.waitingForActivity = false;
            this.scheduleTaskLocked();
            return update;
        }
    }

    /**
     * Call this regularly while no frames are needed but will be soon, like in a pause. Otherwise, the stream frees everything it can after 10 seconds. {@link #poll()} does this as well.
     */
    public void markActive() {
        this.lastActiveNanos = this.nanoClock.getAsLong();
        if (this.waitingForActivity) {
            synchronized (this.lock) {
                this.waitingForActivity = false;
                this.scheduleTaskLocked();
            }
        }
    }

    /**
     * Gives an update back, so its memory can get used again. Has to get called for every update of {@link #poll()} and {@link #restart()}, also if it didn't get shown, and also after closing the
     * stream. Otherwise, its native memory never gets freed. The pixels of the update are gone after that.
     */
    public void recycle(@NotNull AnimatedFrameUpdate update) {
        ByteBuffer buffer = update.takeOwnedPixels();
        if (buffer == null) return;
        synchronized (this.lock) {
            if (!this.closed && !this.productionFinished && this.canPoolBufferLocked()) {
                this.freeBuffers.addLast(buffer);
                return;
            }
        }
        MemoryUtil.memFree(buffer);
    }

    /**
     * Goes back to the first frame of the first play.
     *
     * @return The complete first frame, so it can get shown right away. It has to go to {@link #recycle} like all others, and {@link #poll()} goes on with the second one. NULL if the first frame
     * isn't ready yet. {@link #poll()} returns it later then, but not if the stream is closed or {@link #hasFailed()}.
     */
    @Nullable
    public AnimatedFrameUpdate restart() {
        synchronized (this.lock) {
            if (this.closed || (this.failure != null)) return null;
            this.generation++;
            this.dropReadyUpdatesLocked();
            ByteBuffer first = this.firstFrame;
            this.restartPending = true;
            // Decided here and not by the task, because a task that is decoding the first frame right now could store it before the next task starts
            this.restartAfterFirstFrame = (first != null);
            this.frameDelivered = (first != null);
            this.fullCanvasPending = false;
            this.productionFinished = false;
            this.lastActiveNanos = this.nanoClock.getAsLong();
            this.scheduleTaskLocked();
            if (first == null) return null;
            AnimatedFrameUpdate update = new AnimatedFrameUpdate(0, 0, displayDelayNanos(this.image.getFrame(0)));
            update.setFullCanvas(this.image.getWidth(), this.image.getHeight());
            update.setPixels(first, true);
            return update;
        }
    }

    /**
     * If {@link #poll()} already returned the last frame of the last play. That frame still has to stay visible for its delay, so only ask for this after that.
     *
     * <p>Stays false if the animation plays forever, or if it can't go on, see {@link #hasFailed()}.</p>
     */
    public boolean isFinished() {
        synchronized (this.lock) {
            // Production finishes while the task composes the last frame, so it's only over once no task can add that frame anymore
            return this.productionFinished && !this.taskScheduled && this.readyUpdates.isEmpty() && !this.restartPending;
        }
    }

    /**
     * If no more frames can get decoded, because the first one is broken or the file of the image changed. All frames that came before are still fine, and {@link #poll()} still returns the ones that
     * were ready already.
     *
     * <p>If a later frame is broken, that's no failure. The animation only plays the frames before it then.</p>
     */
    public boolean hasFailed() {
        return this.getFailure() != null;
    }

    /**
     * Why {@link #hasFailed()} is true, or NULL if it isn't. Already got logged.
     */
    @Nullable
    public Throwable getFailure() {
        synchronized (this.lock) {
            return this.failure;
        }
    }

    /**
     * How many bytes of native memory the stream has right now. Updates that didn't get recycled yet don't count.
     */
    public long getNativeMemoryBytes() {
        synchronized (this.lock) {
            long bytes = (this.firstFrame != null) ? this.firstFrame.capacity() : 0L;
            for (AnimatedFrameUpdate update : this.readyUpdates) bytes += ownedBytes(update);
            for (ByteBuffer buffer : this.freeBuffers) bytes += buffer.capacity();
            return bytes;
        }
    }

    /**
     * Closes the file of the image right away, also if a frame gets decoded right now. Works in every thread. No more frames can get decoded after that, so this is only for streams that nobody needs
     * anymore, but that have to get closed in another thread. {@link #close()} still has to get called there.
     */
    public void closeSource() {
        synchronized (this.lock) {
            this.sourceClosed = true;
        }
        this.image.close();
    }

    /**
     * Frees the memory of the stream and closes the image. Only call this in the thread that uses the stream. For all other threads, there is {@link #closeSource()}. Closing it again does nothing.
     *
     * <p><b>Never use the pixels of an update after this</b>, because their memory can be gone, which can crash the game. Updates that didn't get recycled yet still have to go to {@link #recycle}.</p>
     */
    @Override
    public void close() {
        ByteBuffer first;
        boolean taskRunning;
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.sourceClosed = true;
            this.generation++;
            this.dropReadyUpdatesLocked();
            this.freePooledBuffersLocked();
            // A running task may still read the first frame or use the decoder, so it frees them itself when it notices the stream got closed
            taskRunning = this.taskScheduled;
            first = taskRunning ? null : this.firstFrame;
            if (!taskRunning) this.firstFrame = null;
        }
        // The source gets closed in any case, so the file of the image is never open anymore once the stream got closed
        this.image.close();
        if (taskRunning) return;
        if (first != null) MemoryUtil.memFree(first);
        this.releaseDecodingState();
    }

    private void runTask() {
        long taskGeneration;
        boolean restart;
        boolean restartAfterFirst;
        boolean fullCanvas;
        ByteBuffer first;
        synchronized (this.lock) {
            if (this.closed) {
                this.finishClosedTaskLocked();
                return;
            }
            if (!this.wantsMoreUpdatesLocked()) {
                this.stopTaskLocked();
                return;
            }
            taskGeneration = this.generation;
            restart = this.restartPending;
            restartAfterFirst = this.restartAfterFirstFrame;
            fullCanvas = this.fullCanvasPending;
            this.restartPending = false;
            this.fullCanvasPending = false;
            first = this.firstFrame;
        }
        AnimatedFrameUpdate update = null;
        Throwable taskFailure = null;
        try {
            if (restart) this.applyRestart(restartAfterFirst ? first : null);
            if (!this.isProductionFinished()) update = this.produceNextUpdate(fullCanvas, first);
        } catch (Throwable ex) {
            taskFailure = ex;
            // Reads fail once the source got closed, which is no error
            if (!this.sourceClosed) this.logFailure(ex);
        }
        synchronized (this.lock) {
            if (taskFailure != null) {
                this.failure = taskFailure;
                // A failed stream never decodes again, so its source gets closed right away, which also releases its file.
                // This happens before the task counts as stopped, so a close() at the same time never releases the same state again.
                this.releaseDecodingState();
                this.image.close();
            }
            if (update != null) {
                if (!this.closed && (taskGeneration == this.generation)) {
                    this.readyUpdates.addLast(update);
                } else {
                    this.discardLocked(update);
                }
            }
            if (this.closed) {
                this.finishClosedTaskLocked();
            } else if (this.wantsMoreUpdatesLocked()) {
                this.executor.execute(this::runTask);
            } else {
                this.stopTaskLocked();
            }
        }
    }

    private void logFailure(@NotNull Throwable failure) {
        if (failure instanceof ImageSourceChangedException) {
            LOGGER.warn("[PERSEPHONE] Stopped playing the {} image, because its file changed after it got loaded or can't get read anymore ({}): {}", this.image.getFormatName(), failure.getMessage(), this.sourceName);
        } else {
            LOGGER.error("[PERSEPHONE] Failed to decode the {} image: {}", this.image.getFormatName(), this.sourceName, failure);
        }
    }

    /**
     * Decodes and composes the next frame and returns its update, or NULL if the frame turned out broken and got cut from the animation.
     */
    @Nullable
    private AnimatedFrameUpdate produceNextUpdate(boolean fullCanvas, @Nullable ByteBuffer first) throws IOException {
        int index = this.nextFrameIndex;
        int play = this.nextPlay;
        AnimatedImageFrame frame = this.image.getFrame(index);
        AnimatedFrameUpdate update = new AnimatedFrameUpdate(index, play, displayDelayNanos(frame));
        if ((index == 0) && (first != null)) {
            // Every play starts with the same canvas, so later plays reuse the stored first frame instead of decoding it again
            if (this.playableFrameCount > 1) this.ensureCompositor().restoreFirstFrame(first);
            update.setFullCanvas(this.image.getWidth(), this.image.getHeight());
            update.setPixels(first, true);
            update.setContentUnchanged((this.playableFrameCount == 1) && !fullCanvas);
            this.advance(index, play);
            return update;
        }
        AnimatedFrameCompositor activeCompositor = this.ensureCompositor();
        try {
            activeCompositor.composeFrame(index, this.ensureDecoder(), update);
        } catch (ImageSourceChangedException ex) {
            // No problem of this frame, so cutting the animation before it would not help
            throw ex;
        } catch (IOException ex) {
            if (index == 0) throw ex;
            // Like browsers, keep playing all frames before the broken one
            LOGGER.warn("[PERSEPHONE] Frame {} of the {} image is corrupted, so the animation only plays the frames before it: {}", index, this.image.getFormatName(), this.sourceName, ex);
            this.playableFrameCount = index;
            this.nextFrameIndex = 0;
            this.nextPlay = play + 1;
            this.updateProductionFinished();
            return null;
        }
        if (fullCanvas) update.setFullCanvas(this.image.getWidth(), this.image.getHeight());
        if (index == 0) {
            ByteBuffer snapshot = MemoryUtil.memAlloc(this.canvasBytes);
            activeCompositor.writePixels(update, snapshot);
            if (!this.storeFirstFrame(snapshot)) return null;
            update.setPixels(snapshot, true);
            // The stored first frame is all a single-frame animation ever shows, so the canvas is not needed anymore
            if (this.playableFrameCount == 1) this.releaseDecodingState();
        } else if (update.getRectangleCount() == 0) {
            // Frames without visible pixels that dispose nothing (like GIF frames outside the canvas) only take up their time, so they need no pixels and no upload
            update.setContentUnchanged(true);
        } else {
            ByteBuffer buffer = this.takeBuffer((int) (update.getPixelCount() * 4L));
            activeCompositor.writePixels(update, buffer);
            update.setPixels(buffer, false);
        }
        this.advance(index, play);
        return update;
    }

    /**
     * @param shownFirstFrame The stored first frame if the consumer already shows it, so decoding continues with the frame after it.
     */
    private void applyRestart(@Nullable ByteBuffer shownFirstFrame) {
        this.nextFrameIndex = 0;
        this.nextPlay = 0;
        if (shownFirstFrame != null) {
            if (this.playableFrameCount > 1) this.ensureCompositor().restoreFirstFrame(shownFirstFrame);
            this.advance(0, 0);
        } else {
            this.updateProductionFinished();
        }
    }

    private void advance(int index, int play) {
        int next = index + 1;
        if (next >= this.playableFrameCount) {
            this.nextFrameIndex = 0;
            this.nextPlay = play + 1;
        } else {
            this.nextFrameIndex = next;
            this.nextPlay = play;
        }
        this.updateProductionFinished();
    }

    private void updateProductionFinished() {
        boolean finished = (this.plays != AnimatedImage.INFINITE_PLAYS) && (this.nextPlay >= this.plays);
        synchronized (this.lock) {
            this.productionFinished = finished;
        }
        // Nothing gets composed anymore until a restart, which starts from the stored first frame or a fresh canvas
        if (finished) this.releaseDecodingState();
    }

    private boolean isProductionFinished() {
        synchronized (this.lock) {
            return this.productionFinished;
        }
    }

    private boolean storeFirstFrame(@NotNull ByteBuffer snapshot) {
        synchronized (this.lock) {
            if (!this.closed && (this.firstFrame == null)) {
                this.firstFrame = snapshot;
                return true;
            }
        }
        MemoryUtil.memFree(snapshot);
        return false;
    }

    @NotNull
    private ByteBuffer takeBuffer(int bytes) {
        ByteBuffer buffer = null;
        synchronized (this.lock) {
            // Prefer a pooled buffer that is big enough, otherwise grow the biggest one
            ByteBuffer biggest = null;
            for (Iterator<ByteBuffer> iterator = this.freeBuffers.iterator(); iterator.hasNext(); ) {
                ByteBuffer candidate = iterator.next();
                if (candidate.capacity() >= bytes) {
                    iterator.remove();
                    buffer = candidate;
                    break;
                }
                if ((biggest == null) || (candidate.capacity() > biggest.capacity())) biggest = candidate;
            }
            if ((buffer == null) && (biggest != null)) {
                this.freeBuffers.remove(biggest);
                buffer = biggest;
            }
        }
        if (buffer == null) return MemoryUtil.memAlloc(bytes);
        if (buffer.capacity() < bytes) return MemoryUtil.memRealloc(buffer, bytes);
        return buffer;
    }

    @NotNull
    private AnimatedFrameCompositor ensureCompositor() {
        AnimatedFrameCompositor active = this.compositor;
        if (active == null) {
            active = new AnimatedFrameCompositor(this.image);
            this.compositor = active;
        }
        return active;
    }

    @NotNull
    private AnimatedFrameDecoder ensureDecoder() {
        AnimatedFrameDecoder active = this.decoder;
        if (active == null) {
            active = this.image.createFrameDecoder();
            this.decoder = active;
        }
        return active;
    }

    private void releaseDecodingState() {
        AnimatedFrameDecoder activeDecoder = this.decoder;
        this.decoder = null;
        if (activeDecoder != null) activeDecoder.close();
        AnimatedFrameCompositor activeCompositor = this.compositor;
        this.compositor = null;
        if (activeCompositor != null) activeCompositor.release();
    }

    private void stopTaskLocked() {
        this.taskScheduled = false;
        /*
         * markActive() only starts decoding again while the stream waits for activity. The flag gets set before the stream checks once more if it wants more frames,
         * and markActive() reads it after writing its activity, so activity that came in after the task decided to stop gets noticed by one of them.
         */
        this.waitingForActivity = true;
        if (this.wantsMoreUpdatesLocked()) {
            this.scheduleTaskLocked();
            return;
        }
        this.scheduleTrimCheckLocked();
    }

    private boolean isInactiveLocked() {
        return (this.nanoClock.getAsLong() - this.lastActiveNanos) >= INACTIVITY_TIMEOUT_NANOS;
    }

    private boolean wantsMoreUpdatesLocked() {
        if (this.closed || (this.failure != null) || (this.productionFinished && !this.restartPending)) return false;
        // Nobody watches the animation, so decoding waits until it gets wanted again
        if (this.isInactiveLocked()) return false;
        return this.readyUpdates.size() < this.targetQueuedUpdates;
    }

    /**
     * Ready and pooled buffers together never exceed the number of ready frames, so pooling never holds more memory than a full queue.
     */
    private boolean canPoolBufferLocked() {
        return (this.freeBuffers.size() + this.readyUpdates.size()) < this.targetQueuedUpdates;
    }

    private void scheduleTaskLocked() {
        if (this.taskScheduled || !this.wantsMoreUpdatesLocked()) return;
        this.taskScheduled = true;
        this.executor.execute(this::runTask);
    }

    private void scheduleTrimCheckLocked() {
        if (this.trimCheckScheduled || this.closed) return;
        if (this.readyUpdates.isEmpty() && this.freeBuffers.isEmpty()) return;
        this.trimCheckScheduled = true;
        long delay = Math.max(0L, (this.lastActiveNanos + INACTIVITY_TIMEOUT_NANOS) - this.nanoClock.getAsLong());
        this.executor.schedule(this::runTrimCheck, delay, TimeUnit.NANOSECONDS);
    }

    private void runTrimCheck() {
        synchronized (this.lock) {
            this.trimCheckScheduled = false;
            if (this.closed) return;
            if (!this.isInactiveLocked()) {
                this.scheduleTrimCheckLocked();
                return;
            }
            // A running task would compete with dropping its updates, so the check runs again once it stopped
            if (this.taskScheduled) return;
            this.waitingForActivity = true;
            if (!this.frameDelivered) {
                // Nobody has seen anything yet, so everything can go, and the image starts at its first frame like it would have without the wait
                this.generation++;
                this.dropReadyUpdatesLocked();
                if (this.firstFrame != null) MemoryUtil.memFree(this.firstFrame);
                this.firstFrame = null;
                this.releaseDecodingState();
                this.productionFinished = false;
                this.restartPending = true;
                this.restartAfterFirstFrame = false;
            } else if (!this.productionFinished && !this.readyUpdates.isEmpty()) {
                // The last frames of an animation without frames left to decode can't get decoded again, so they stay
                this.generation++;
                this.dropReadyUpdatesLocked();
                // The consumer still has an older frame than the canvas, so the next update has to cover all of it
                this.fullCanvasPending = true;
            }
            this.freePooledBuffersLocked();
        }
    }

    private void finishClosedTaskLocked() {
        this.taskScheduled = false;
        ByteBuffer first = this.firstFrame;
        this.firstFrame = null;
        if (first != null) MemoryUtil.memFree(first);
        // The decoding state and the source are only used by tasks, and no other task can run anymore
        this.releaseDecodingState();
        this.image.close();
    }

    private void dropReadyUpdatesLocked() {
        AnimatedFrameUpdate update;
        while ((update = this.readyUpdates.pollFirst()) != null) {
            this.discardLocked(update);
        }
    }

    private void discardLocked(@NotNull AnimatedFrameUpdate update) {
        ByteBuffer buffer = update.takeOwnedPixels();
        if (buffer == null) return;
        if (!this.closed && this.canPoolBufferLocked()) {
            this.freeBuffers.addLast(buffer);
        } else {
            MemoryUtil.memFree(buffer);
        }
    }

    private void freePooledBuffersLocked() {
        ByteBuffer buffer;
        while ((buffer = this.freeBuffers.pollFirst()) != null) {
            MemoryUtil.memFree(buffer);
        }
    }

    private static long ownedBytes(@NotNull AnimatedFrameUpdate update) {
        ByteBuffer pixels = update.getPixels();
        return ((pixels != null) && !update.hasSharedPixels()) ? pixels.capacity() : 0L;
    }

    private static long displayDelayNanos(@NotNull AnimatedImageFrame frame) {
        return Math.max(MIN_FRAME_DELAY_NANOS, frame.delayNanos());
    }

    private static int resolveTargetQueuedUpdates(@NotNull AnimatedImage image, int canvasBytes) {
        long totalDelay = 0L;
        for (int i = 0; i < image.getFrameCount(); i++) {
            totalDelay += displayDelayNanos(image.getFrame(i));
        }
        long averageDelay = Math.max(MIN_FRAME_DELAY_NANOS, totalDelay / image.getFrameCount());
        long wanted = (QUEUED_PLAYBACK_NANOS + averageDelay - 1L) / averageDelay;
        long affordable = QUEUED_BYTES_LIMIT / canvasBytes;
        return (int) Math.max(MIN_QUEUED_UPDATES, Math.min(Math.min(MAX_QUEUED_UPDATES, wanted), affordable));
    }

    /**
     * The threads that decode the frames of all images. They end if there is nothing to decode for a while.<br>
     * They have the normal priority of {@link DaemonThreads}, which is lower than the one of the render thread on computers with more than 4 processors. <b>Never use an even lower one:</b> Windows nearly stops such threads while others need all
     * processors, for example while a world gets loaded, and all animations would stand still.
     */
    private static final class DecoderPools {

        private static final long KEEP_ALIVE_SECONDS = 30L;
        private static final ScheduledExecutorService ANIMATIONS = create("Persephone-AnimationDecoder");
        /** Has its own threads, so animations don't freeze while lots of big images get loaded. */
        private static final ScheduledExecutorService STILL_IMAGES = create("Persephone-ImageDecoder");

        @NotNull
        private static ScheduledExecutorService create(@NotNull String name) {
            int threads = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 3);
            ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(threads, DaemonThreads.factory(name));
            executor.setKeepAliveTime(KEEP_ALIVE_SECONDS, TimeUnit.SECONDS);
            executor.allowCoreThreadTimeOut(true);
            return executor;
        }

    }

}
