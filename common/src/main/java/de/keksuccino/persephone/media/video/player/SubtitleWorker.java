package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.video.container.Packet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Draws the subtitles of a player on its own thread, a few pictures ahead, so they are ready exactly when their picture gets shown. Knows nothing about the game, the GPU or the format of the subtitles.<br><br>
 *
 * <b>Threads:</b> {@link #request(List, SubtitleCanvas, boolean)} gets called for every frame of the game and tells what is needed next. {@link #show(Opener, long, boolean)} and {@link #close()} can get called by any thread.
 * Everything else belongs to the thread that calls {@link #run()}.<br><br>
 *
 * <b>Costs:</b> Most of the time, there are no subtitles or they don't change, and the renderer tells how long that stays like this. Then nothing gets drawn, compared or uploaded at all. When nobody looks at the video
 * for {@link PlaybackEngine#IDLE_NANOS}, everything gets freed and opened again later.
 */
final class SubtitleWorker {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The return value of {@link #work()} when the player is closed. */
    static final long FINISHED = -1L;
    /** The return value of {@link #work()} when there is nothing to do until something changes. */
    static final long WAIT_FOR_CHANGE = Long.MAX_VALUE;
    /** How far the packets get read in advance, in microseconds. Drawing the first moment of a sign can need fonts from a slow drive, so this is the time for things like that. */
    private static final long READ_AHEAD = 10_000_000L;
    /** If the needed packets are this much further than the ones that got read, going there directly is faster than reading everything in between. */
    private static final long MAX_SKIPPED = 30_000_000L;
    /** How much of the subtitles behind the current position stays in memory, in microseconds. Jumping back this far never has to read anything. */
    private static final long KEPT_TIME = 120_000_000L;
    /** How many moments {@link #drawnMoments} can have. Has to be more than one request has, otherwise finished moments would get forgotten and drawn again and again. */
    private static final int MAX_REMEMBERED_MOMENTS = 16;

    private final SubtitleSink sink;
    private final BiConsumer<Opener, Exception> problemListener;
    private final Runnable readerWaker;
    private final LongSupplier nanoTime;
    private final Object lock = new Object();

    // What should happen. Guarded by the lock
    /** NULL for no subtitles. */
    @Nullable
    private Opener opener;
    private long offset;
    /** If what is visible doesn't belong to the chosen subtitles anymore. */
    private boolean clearRequested;
    /** The last request. Empty if there was none since the subtitles got chosen or freed. */
    private List<SubtitleMoment> moments = List.of();
    private boolean running;
    @Nullable
    private SubtitleCanvas canvas;
    private boolean closed;
    private long requestNanos;
    /** Gets read without the lock while a read waits for a download. */
    private volatile boolean workRequested;
    /** If there was no memory for an update, so the worker has to try it again in the next frame, even if nothing else changes. */
    private boolean memoryMissing;

    // Everything below belongs to the thread of the worker

    /** What {@link #reader} got opened with. */
    @Nullable
    private Opener usedOpener;
    @Nullable
    private SubtitleReader reader;
    /** How much later the time in the subtitles is than the one in the video, in microseconds. */
    private long usedOffset;
    /** The part of the video whose packets the renderer has already, in microseconds. */
    private long readFrom;
    private long readUntil;
    /** If the last read got interrupted, so what is needed at the moment could still be missing. */
    private boolean waitingForDownload;
    /** If there is something to draw, so reads must not wait for a download. Everything that is known already has to get visible first. */
    private boolean drawingWaits;

    /** What the texture shows after the last update that got staged. */
    private List<SubtitleImage> images = List.of();
    @Nullable
    private SubtitleCanvas imagesCanvas;
    /** The last moment that is completely done, NULL if the next one has to get drawn in any case. */
    @Nullable
    private SubtitleMoment drawnMoment;
    /** The last few moments that got drawn, because some get left out if there isn't enough time for them. */
    private final ArrayDeque<SubtitleMoment> drawnMoments = new ArrayDeque<>();
    /** If some packets for the last moment could still be missing, because they weren't downloaded yet. */
    private boolean drawnIncomplete;
    /** Until which position the last result stays the same. */
    private long unchangedUntil;
    /** How long drawing took the last time it did something, in microseconds. */
    private long drawingTime;

    // An update that waits for memory
    @Nullable
    private SubtitleUpdate pendingUpdate;
    private List<SubtitleImage> pendingImages = List.of();
    private SubtitleMoment pendingMoment;

    /**
     * @param problemListener Gets called by the thread of the worker if subtitles can't get opened or drawn. They count as removed then.
     * @param readerWaker Has to make a reader that waits for a download check if it got cancelled, see {@link Opener#open(BooleanSupplier)}. Without it, the worker would only notice new requests when more of the video is there.
     * @param nanoTime A clock that never jumps.
     */
    SubtitleWorker(@NotNull SubtitleSink sink, @NotNull BiConsumer<Opener, Exception> problemListener, @NotNull Runnable readerWaker, @NotNull LongSupplier nanoTime) {
        this.sink = sink;
        this.problemListener = problemListener;
        this.readerWaker = readerWaker;
        this.nanoTime = nanoTime;
        this.requestNanos = nanoTime.getAsLong();
    }

    // -------- Any thread --------

    /**
     * Shows other subtitles from now on, or the same ones at other times.
     *
     * @param opener NULL for no subtitles. Nothing gets opened again if it's the same object as before.
     * @param offset How much later the time in the subtitles is than the one in the video, in microseconds.
     * @param clear If everything that is visible has to disappear right away. Otherwise, it stays until the first new subtitles are ready, so changing an option doesn't make them flicker.
     */
    void show(@Nullable Opener opener, long offset, boolean clear) {
        synchronized (this.lock) {
            this.opener = opener;
            this.offset = offset;
            this.clearRequested |= clear;
            this.wake();
        }
    }

    /**
     * Tells which subtitles are needed next.
     *
     * @param moments The one that is visible right now, and the ones after it.
     * @param running If the next moments come on their own, because the video plays.
     */
    void request(@NotNull List<SubtitleMoment> moments, @NotNull SubtitleCanvas canvas, boolean running) {
        synchronized (this.lock) {
            this.requestNanos = this.nanoTime.getAsLong();
            if ((this.opener == null) || (moments.equals(this.moments) && (running == this.running) && canvas.equals(this.canvas) && !this.memoryMissing)) return;
            this.moments = moments;
            this.running = running;
            this.canvas = canvas;
            this.wake();
        }
    }

    void close() {
        synchronized (this.lock) {
            this.closed = true;
            this.wake();
        }
    }

    /** Needs the lock. */
    private void wake() {
        // Comes first, because waiting readers look at it when they wake up
        this.workRequested = true;
        this.lock.notifyAll();
        this.readerWaker.run();
    }

    // -------- The thread of the worker --------

    /**
     * Works until the player gets closed.
     */
    void run() {
        try {
            long wait;
            while ((wait = this.work()) != FINISHED) {
                if (wait <= 0L) continue;
                synchronized (this.lock) {
                    if (!this.workRequested) this.lock.wait(Math.max(1L, wait / 1_000_000L));
                }
            }
        } catch (InterruptedException ex) {
            this.closeReader();
        }
    }

    /**
     * Does the next small piece of work.
     *
     * @return How many nanoseconds the thread can wait if nothing changes until then, or {@link #FINISHED}.
     */
    long work() {
        Opener opener;
        long offset;
        List<SubtitleMoment> moments;
        SubtitleCanvas canvas;
        boolean running;
        boolean clear;
        boolean closed;
        long idleNanos;
        synchronized (this.lock) {
            this.workRequested = false;
            idleNanos = this.nanoTime.getAsLong() - this.requestNanos;
            // The next request has to wake up the worker, also if it's the same one as before
            if ((this.opener == null) || (idleNanos >= PlaybackEngine.IDLE_NANOS)) this.moments = List.of();
            opener = this.opener;
            offset = this.offset;
            moments = this.moments;
            canvas = this.canvas;
            running = this.running;
            clear = this.clearRequested;
            this.clearRequested = false;
            closed = this.closed;
        }
        if (closed) {
            this.closeReader();
            return FINISHED;
        }
        // Without a request, either there are no subtitles or nobody looked at the video for a while
        if (moments.isEmpty() || (opener != this.usedOpener)) this.closeReader();
        if (moments.isEmpty() || clear) this.clearImages();
        if (moments.isEmpty()) return WAIT_FOR_CHANGE;
        try {
            if (offset != this.usedOffset) this.forgetMoments();
            this.usedOffset = offset;
            if (this.reader == null) this.open(opener);
            return this.work(moments, canvas, running) ? 0L : Math.max(1L, PlaybackEngine.IDLE_NANOS - idleNanos);
        } catch (PacketReader.CancelledException ex) {
            // Opening them had to wait for a download. The next call tries it again if they are still needed
        } catch (IOException | RuntimeException ex) {
            this.fail(opener, ex);
        } catch (OutOfMemoryError | StackOverflowError | LinkageError ex) {
            this.fail(opener, new IOException("Unexpected error while drawing subtitles", ex));
        }
        return 0L;
    }

    private void fail(@NotNull Opener opener, @NotNull Exception problem) {
        synchronized (this.lock) {
            // Somebody could have chosen other ones in the meantime
            if (this.opener == opener) this.opener = null;
        }
        this.closeReader();
        this.problemListener.accept(opener, problem);
    }

    private void open(@NotNull Opener opener) throws IOException {
        this.usedOpener = opener;
        this.drawingWaits = false;
        this.reader = opener.open(() -> this.workRequested || this.drawingWaits);
        this.readFrom = Long.MAX_VALUE;
        this.readUntil = Long.MIN_VALUE;
        this.waitingForDownload = false;
    }

    /**
     * @return False if there is nothing to do until the next request.
     */
    private boolean work(@NotNull List<SubtitleMoment> moments, @NotNull SubtitleCanvas canvas, boolean running) throws IOException {
        if (this.pendingUpdate != null) return this.stagePending();
        boolean canvasChanged = !canvas.equals(this.imagesCanvas);
        SubtitleMoment moment = canvasChanged ? moments.get(0) : this.findNextMoment(moments, running);
        this.drawingWaits = moment != null;
        if (moment != null) {
            long position = this.getPosition(moment);
            if (this.waitingForDownload || !this.readPackets(position, position)) this.draw(moment, canvas, canvasChanged);
            return true;
        }
        // If something is missing, the start of it is the moment that is visible right now
        long position = this.getPosition(moments.get(this.waitingForDownload ? 0 : (moments.size() - 1)));
        if (this.readPackets(position, position + READ_AHEAD)) return true;
        this.discardPackets(moments);
        return false;
    }

    /**
     * The time in the subtitles.
     */
    private long getPosition(@NotNull SubtitleMoment moment) {
        return moment.position() + this.usedOffset;
    }

    @Nullable
    private SubtitleMoment findNextMoment(@NotNull List<SubtitleMoment> moments, boolean running) {
        SubtitleMoment current = moments.get(0);
        // The video could have stopped at a moment that got left out
        if (!running && !this.drawnMoments.contains(current)) return current;
        for (int i = this.countDrawnMoments(moments); i < moments.size(); i++) {
            SubtitleMoment moment = moments.get(i);
            if (!running || (i == (moments.size() - 1)) || (this.drawnMoment == null) || (this.drawnMoment.seek() != moment.seek())) return moment;
            // If the next moment starts before this one could be finished, it's better to work on that one. After a seek, there is nothing to show yet, so every moment is better than none
            if ((moments.get(i + 1).time() - current.time()) >= this.drawingTime) return moment;
        }
        return null;
    }

    /**
     * How many moments at the start of the list are done.
     */
    private int countDrawnMoments(@NotNull List<SubtitleMoment> moments) {
        if (this.drawnMoment == null) return 0;
        int count = moments.indexOf(this.drawnMoment) + 1;
        if (count > 0) return count;
        // Something unexpected happened. After a seek, everything has to get drawn again. But nobody knows exactly which pictures a slow game shows, so the last moment can also be a wrong guess, and the ones before it are still right
        while ((count < moments.size()) && this.drawnMoments.contains(moments.get(count))) count++;
        return count;
    }

    /**
     * Reads the next packet if there could be one that is needed between two positions.
     *
     * @return False if everything is there already or can't get read at the moment.
     */
    private boolean readPackets(long from, long until) throws IOException {
        Packet packet;
        try {
            if ((from < this.readFrom) || ((this.readUntil != Long.MAX_VALUE) && (from > (this.readUntil + MAX_SKIPPED)))) {
                long start = Math.max(0L, from);
                this.reader.seek(start * 1000L);
                this.readFrom = Math.min(from, start);
                this.readUntil = start;
            }
            if ((until < this.readUntil) || (this.readUntil == Long.MAX_VALUE)) return false;
            packet = this.reader.read();
        } catch (PacketReader.CancelledException ex) {
            this.waitingForDownload = true;
            return false;
        } catch (IOException ex) {
            // The source of the video got closed or is broken. The video notices that too and tells it, and everything up to here can still get shown
            if (!(ex instanceof ClosedChannelException)) LOGGER.warn("[PERSEPHONE] The rest of the subtitles of a video can't get read.", ex);
            this.readUntil = Long.MAX_VALUE;
            return false;
        }
        this.waitingForDownload = false;
        if (packet == null) {
            this.readUntil = Long.MAX_VALUE;
            return true;
        }
        long time = packet.timestampNanos() / 1000L;
        this.reader.getRenderer().add(packet.data(), packet.offset(), packet.size(), packet.timestampNanos(), packet.durationNanos());
        this.readUntil = Math.max(this.readUntil, time + 1L);
        // Only counts if it really was missing. After the end of a loop, old packets come again, and drawing the end again would make the reader jump back there
        if (this.drawnIncomplete && (this.drawnMoment != null) && (time <= this.getPosition(this.drawnMoment))) this.forgetMoments();
        // The renderer didn't know this packet when it told how long nothing changes
        this.unchangedUntil = Math.min(this.unchangedUntil, time);
        return true;
    }

    /**
     * Frees packets that are far behind, so the memory doesn't grow with the length of the video.
     */
    private void discardPackets(@NotNull List<SubtitleMoment> moments) {
        // Not always the first one, because after the end of a loop comes the start of the video
        long earliest = Long.MAX_VALUE;
        for (SubtitleMoment moment : moments) earliest = Math.min(earliest, this.getPosition(moment));
        long start = earliest - KEPT_TIME;
        // Many packets at once, not every single one
        if (this.readFrom > (start - KEPT_TIME)) return;
        if (this.reader.getRenderer().discardBefore(start * 1000L)) this.readFrom = start;
    }

    private void draw(@NotNull SubtitleMoment moment, @NotNull SubtitleCanvas canvas, boolean canvasChanged) {
        long position = this.getPosition(moment);
        boolean goesOn = !canvasChanged && (this.drawnMoment != null) && (position >= this.getPosition(this.drawnMoment));
        this.drawnIncomplete = this.waitingForDownload;
        if (goesOn && (position < this.unchangedUntil)) {
            this.finish(moment, SubtitleUpdate.create(canvas, false, this.images, this.images), this.images);
            return;
        }
        // The ones before belong to the old canvas
        if (canvasChanged) this.forgetMoments();
        long start = this.nanoTime.getAsLong();
        SubtitleRenderer renderer = this.reader.getRenderer();
        List<SubtitleImage> newImages = renderer.render(position * 1000L, canvas);
        // Rounded down, because something that changes a fraction of a microsecond later already counts for the next one
        this.unchangedUntil = toMicros(renderer.getUnchangedUntil(position * 1000L));
        this.finish(moment, SubtitleUpdate.create(canvas, canvasChanged, this.images, newImages), newImages);
        this.drawingTime = (this.nanoTime.getAsLong() - start) / 1000L;
    }

    private void finish(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> newImages) {
        this.drawnMoment = moment;
        // If this one is older than others, the texture doesn't show those anymore when their time comes
        this.drawnMoments.removeIf(moment::isDue);
        this.drawnMoments.addLast(moment);
        if (this.drawnMoments.size() > MAX_REMEMBERED_MOMENTS) this.drawnMoments.removeFirst();
        this.pendingUpdate = update;
        this.pendingImages = newImages;
        this.pendingMoment = moment;
        this.stagePending();
    }

    /**
     * Makes everything get drawn again.
     */
    private void forgetMoments() {
        this.drawnMoment = null;
        this.drawnMoments.clear();
    }

    private static long toMicros(long nanos) {
        return (nanos == Long.MAX_VALUE) ? Long.MAX_VALUE : Math.floorDiv(nanos, 1000L);
    }

    /**
     * @return False if there is no memory for the pixels at the moment. Nothing else can get drawn before that, because every update builds on the one before.
     */
    private boolean stagePending() {
        boolean staged = this.sink.stage(this.pendingMoment, this.pendingUpdate, this.pendingImages);
        synchronized (this.lock) {
            this.memoryMissing = !staged;
        }
        if (!staged) return false;
        this.images = this.pendingImages;
        this.imagesCanvas = this.pendingUpdate.canvas();
        this.pendingUpdate = null;
        this.pendingImages = List.of();
        return true;
    }

    /**
     * Empties the texture. The next update is a complete one.
     */
    private void clearImages() {
        this.images = List.of();
        this.imagesCanvas = null;
        this.pendingUpdate = null;
        this.pendingImages = List.of();
        this.sink.clear();
    }

    private void closeReader() {
        SubtitleReader reader = this.reader;
        this.reader = null;
        this.usedOpener = null;
        this.forgetMoments();
        this.waitingForDownload = false;
        if (reader != null) reader.close();
    }

    /**
     * Opens subtitles on the thread of the worker, also again after they weren't needed for a while.
     */
    @FunctionalInterface
    interface Opener {

        /**
         * @param cancelled Everything that waits for a download has to stop with a {@link PacketReader.CancelledException} as soon as this returns true, see {@link SubtitleReader}.
         */
        @NotNull
        SubtitleReader open(@NotNull BooleanSupplier cancelled) throws IOException;

    }

}
