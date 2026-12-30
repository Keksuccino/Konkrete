package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;

/**
 * Records the pictures of a loop while it gets decoded. All of them have to get added, from the first one to the last one. That only takes a reference to their frames. The work happens in {@link #record()}, one picture at a
 * time, so it can wait for a moment where nothing else is urgent. Every picture that waits for that keeps its memory.<br><br>
 *
 * It gives up as soon as it's clear that the recording doesn't get complete or needs too much memory. From the second picture on, the size of the pictures so far and the length of the video tell how large everything will
 * get. Most videos that are too long only cost a few pictures of work because of that, and don't fill the memory for nothing.<br><br>
 *
 * <b>Has to end with {@link #finish()} or {@link #cancel()}</b>, because it keeps the last picture, the waiting ones and its part of the memory.
 */
public final class LoopRecorder {

    /**
     * A loop can start with a lot of motion and be calm after that. In real videos, the first second needed up to 5 times more memory per picture than the whole loop on average. So at the start, the estimate may be this many
     * memory sizes too large. It gets less until the end of the loop. Giving up too early would be worse than recording for nothing, because then every loop has to get decoded.
     */
    private static final double START_TOLERANCE = 5.0D;
    /** The first pictures can be even further away from the average. So with a single difference, the estimate may be this many memory sizes larger than that. With 10 differences, it's a tenth of it, and so on. */
    private static final double FIRST_TOLERANCE = 10.0D;

    private final LoopMemory memory;
    private final long start;
    private final long duration;
    /** The pictures that aren't recorded yet. The recorder has its own reference to their frames. */
    private final ArrayDeque<DecodedPicture> waiting = new ArrayDeque<>();
    @Nullable
    private BlockRows blockRows;
    @Nullable
    private LoopRecording recording;
    private LoopRecording.Cursor cursor;
    /** The last picture. Its pixels are what the next one gets compared to. */
    @Nullable
    private VideoFrame previous;
    private long previousTime;
    private long firstPictureBytes;
    private boolean suitable = true;
    /** See {@link #isWorthAnotherTry()}. */
    private boolean worthAnotherTry;

    /**
     * @param start The timestamp that a picture at the start of the video has in this loop, in microseconds.
     * @param duration How long the video is in microseconds, or 0 if that isn't known.
     */
    public LoopRecorder(@NotNull LoopMemory memory, long start, long duration) {
        this.memory = memory;
        this.start = start;
        this.duration = duration;
    }

    /**
     * Adds the next picture. The caller can release it right afterwards.
     */
    public void add(@NotNull DecodedPicture picture) {
        if (!this.suitable) return;
        picture.frame.retain();
        this.waiting.add(picture);
    }

    /**
     * How many pictures wait for {@link #record()}.
     */
    public int getWaitingPictures() {
        return this.waiting.size();
    }

    /**
     * Records the picture that waits for the longest time. Does nothing if there is none.
     *
     * @return False if this loop can't get recorded. Everything is freed already then, and {@link #isWorthAnotherTry()} tells if a later loop could work.
     */
    public boolean record() {
        DecodedPicture picture = this.waiting.poll();
        if (picture == null) return this.suitable;
        try {
            this.suitable = this.write(picture, picture.timestamp - this.start);
        } finally {
            picture.frame.release();
        }
        if (!this.suitable) this.cancel();
        return this.suitable;
    }

    /**
     * If {@link #record()} only failed because there wasn't enough memory left at that moment, mostly because of the recordings of other videos. If the video itself is too large or can't get recorded, this is false, and every other
     * try would fail too.
     */
    public boolean isWorthAnotherTry() {
        return this.worthAnotherTry;
    }

    private boolean write(DecodedPicture picture, long time) {
        if (this.recording == null) {
            this.recording = new LoopRecording(this.memory, picture);
            this.cursor = this.recording.new Cursor();
            this.blockRows = BlockRows.create(this.recording.format);
            if (!LoopRecording.canStore(this.blockRows.getMaxBytes(this.recording.width))) return false;
        } else if (!this.recording.fits(picture) || (time <= this.previousTime)) {
            return false;
        }
        this.recording.addPicture(time, picture, this.cursor);
        if (!this.writePixels(picture.frame)) return false;
        if (this.previous == null) this.firstPictureBytes = this.cursor.getOffset();
        this.keep(picture.frame);
        this.previousTime = time;
        return this.isPromising(time);
    }

    private boolean writePixels(VideoFrame frame) {
        PixelFormat format = this.recording.format;
        VideoFrame previous = this.previous;
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            int width = format.planeWidth(plane, this.recording.width);
            int height = format.planeHeight(plane, this.recording.height);
            int maxBytes = this.blockRows.getMaxBytes(width);
            for (int y = 0; y < height; y += BlockRows.BLOCK_SIZE) {
                if (!this.cursor.allocate(maxBytes)) {
                    // Without the other videos, there would be space for more
                    this.worthAnotherTry = this.memory.getAvailable() < (this.memory.getLimit() - this.recording.getBytes());
                    return false;
                }
                byte[] chunk = this.cursor.prepare(maxBytes);
                int rows = Math.min(BlockRows.BLOCK_SIZE, height - y);
                int stride = frame.strides[plane];
                byte[] before = (previous != null) ? previous.planes[plane] : null;
                int beforeStride = (previous != null) ? previous.strides[plane] : 0;
                this.cursor.position = this.blockRows.write(before, VideoFrame.ORIGIN + (y * beforeStride), beforeStride, frame.planes[plane], VideoFrame.ORIGIN + (y * stride), stride, width, rows, y == 0, chunk, this.cursor.position);
            }
        }
        return true;
    }

    private void keep(@Nullable VideoFrame frame) {
        VideoFrame old = this.previous;
        if (frame != null) frame.retain();
        this.previous = frame;
        if (old != null) old.release();
    }

    /**
     * If the whole loop will fit into the memory when it goes on like this. The less of the loop is known, the more tolerant it is, because the rest can be calmer. The first picture is a lot larger than all others, so it
     * doesn't count for the estimate.
     */
    private boolean isPromising(long time) {
        int differences = this.recording.getPictureCount() - 1;
        if ((differences == 0) || (time <= 0L) || (time >= this.duration)) return true;
        double progress = time / (double) this.duration;
        double estimate = this.firstPictureBytes + ((this.cursor.getOffset() - this.firstPictureBytes) / progress);
        double tolerance = 1.0D + (START_TOLERANCE * (1.0D - progress)) + (FIRST_TOLERANCE / differences);
        if (estimate <= ((this.recording.getBytes() + this.memory.getAvailable()) * tolerance)) return true;
        this.worthAnotherTry = estimate <= (this.memory.getLimit() * tolerance);
        return false;
    }

    /**
     * Has to get called after the last picture of the loop. Records everything that still waits.
     *
     * @return The recording, which belongs to the caller then. NULL if there is none.
     */
    @Nullable
    public LoopRecording finish() {
        while (!this.waiting.isEmpty()) this.record();
        LoopRecording recording = this.recording;
        this.recording = null;
        this.cancel();
        return recording;
    }

    /**
     * Throws everything away. Works at any time, and calling it again does nothing.
     */
    public void cancel() {
        this.suitable = false;
        for (DecodedPicture picture : this.waiting) picture.frame.release();
        this.waiting.clear();
        this.keep(null);
        if (this.recording != null) this.recording.free();
        this.recording = null;
        this.cursor = null;
    }

}
