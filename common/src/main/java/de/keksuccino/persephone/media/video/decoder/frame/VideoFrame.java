package de.keksuccino.persephone.media.video.decoder.frame;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The pixels of a decoded frame. Users of a decoder get them through {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#frame}. Codecs extend this class with everything that later
 * frames need when they use it as a reference.<br><br>
 *
 * <b>Only the decoder may change the pixels.</b> It uses them for the next frames too, so everything that somebody else writes into them can appear in later pictures.<br><br>
 *
 * Every plane is one byte array with one unsigned byte per pixel. Pixel {@code (x, y)} of a plane is at {@code ORIGIN + y * strides[plane] + x}:
 * <pre>{@code
 * int luma = frame.planes[0][VideoFrame.ORIGIN + (y * frame.strides[0]) + x] & 0xFF;
 * int u = frame.planes[1][VideoFrame.ORIGIN + ((y >> 1) * frame.strides[1]) + (x >> 1)] & 0xFF;
 * int v = frame.planes[2][VideoFrame.ORIGIN + ((y >> 1) * frame.strides[2]) + (x >> 1)] & 0xFF;
 * }</pre>
 * The memory is larger than the picture. Only the {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#width} and
 * {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#height} tell how much of it is visible. Everything on the right of that and below it is useless, like leftovers of older
 * frames.<br><br>
 *
 * <b>For decoders:</b> The width and height of the memory are multiples of the largest block of the codec, so blocks may reach over the edge of the picture. Between two rows there are
 * {@link #ROW_SLACK} unused bytes, half of them in front of a row and half of them behind it, and the array ends at least 64 bytes after the last row. So code that reads 8 bytes at once can read a
 * few bytes over the start and the end of a row, but it never gets useful pixels there. Never write into these unused bytes.<br><br>
 *
 * Frames get reused, see {@link FramePool}. Everything that keeps a frame owns one reference to it, and has to give it back with {@link #release()}. {@link #retain()} makes another one.
 */
public class VideoFrame {

    /** Number of unused bytes between two rows of a plane. */
    public static final int ROW_SLACK = 64;
    /** Array index of the first pixel of every plane. */
    public static final int ORIGIN = ROW_SLACK / 2;
    /** Value of {@link #finishedRows} for frames that are completely done, no matter if decoding them worked or failed. */
    public static final int ALL_ROWS = Integer.MAX_VALUE;

    /** Width of the memory of the luma plane. The picture itself can be smaller, see the description of this class. */
    public final int alignedWidth;
    /** Height of the memory of the luma plane. The picture itself can be smaller, see the description of this class. */
    public final int alignedHeight;
    /** 1 for monochrome video, otherwise 3. */
    public final int numPlanes;
    /** Y, U and V. The chroma planes of monochrome video are empty arrays. */
    public final byte[][] planes = new byte[3][];
    /** The distance between the starts of two rows in bytes, for every plane. It's always larger than the width of the picture. */
    public final int[] strides = new int[3];

    /**
     * How many rows of luma pixels are completely finished, counted from the top. Other frames may read them (and the chroma rows that belong to them). It gets written after the pixels, so reading it
     * makes the pixels visible to the reading thread.<br>
     * <b>Failed frames get {@link #ALL_ROWS} too</b>, so that nobody waits for them forever. Their pixels are unusable, so {@link #failed} has to get checked as well.
     */
    @ApiStatus.Internal
    public volatile int finishedRows;
    /**
     * If the whole data of the frame got parsed, so everything that parsing later frames needs is complete. Gets written after it, like {@link #finishedRows}. Failed frames get true here too,
     * although nothing is complete, so {@link #failed} has to get checked as well.
     */
    @ApiStatus.Internal
    public volatile boolean parsed;
    /**
     * If decoding the frame failed or got cancelled. Its pixels are unusable then, and the frames that need it fail too. If {@link #finishedRows} or {@link #parsed} only say that the frame is done
     * because it failed, this is already true.
     */
    @ApiStatus.Internal
    public volatile boolean failed;
    private final AtomicInteger references = new AtomicInteger();
    @NotNull
    private final FramePool<?> pool;

    /**
     * Allocates the memory of a frame. Only for the {@link FramePool.Factory factory} of a pool, all others get their frames from {@link FramePool#acquire}.
     */
    public VideoFrame(@NotNull FramePool<?> pool, int alignedWidth, int alignedHeight, int numPlanes) {
        this.pool = pool;
        this.alignedWidth = alignedWidth;
        this.alignedHeight = alignedHeight;
        this.numPlanes = numPlanes;
        for (int plane = 0; plane < 3; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            this.strides[plane] = (alignedWidth >> shift) + ROW_SLACK;
            this.planes[plane] = (plane < numPlanes) ? new byte[ORIGIN + (this.strides[plane] * (alignedHeight >> shift)) + ROW_SLACK] : new byte[0];
        }
    }

    final boolean fits(int alignedWidth, int alignedHeight, int numPlanes) {
        return (this.alignedWidth == alignedWidth) && (this.alignedHeight == alignedHeight) && (this.numPlanes == numPlanes);
    }

    /**
     * Gets called when the frame leaves the pool. Subclasses reset everything in here that must not stay from the last use. The pixels and all fields still have the values of an older frame.<br>
     * <b>Overrides have to call {@code super.start()}</b>, because it resets the reference counter and the progress. Without it, the first {@link #release()} fails, and other threads think that the
     * frame is finished already.
     */
    @ApiStatus.Internal
    protected void start() {
        this.references.set(1);
        this.finishedRows = 0;
        this.parsed = false;
        this.failed = false;
    }

    /**
     * Gets called when nobody uses the frame anymore, right before it goes back to the pool. Large arrays should stay for the next use, but nothing that keeps other frames alive.
     */
    @ApiStatus.Internal
    protected void end() {
    }

    /**
     * If the whole frame is done, so its pixels don't change anymore. That's also the case if decoding it failed. The pixels are unusable then, so {@link #failed} has to get checked as well.
     */
    public final boolean isFinished() {
        return this.finishedRows == ALL_ROWS;
    }

    /**
     * Adds a reference, so the frame only goes back to the pool after {@link #release()} got called once more. For everything that keeps the pixels on its own, for example after the picture they came
     * from gets released.<br>
     * Works on any thread, but only while somebody still has another reference. Otherwise, the memory can already belong to another picture.
     */
    public final void retain() {
        this.references.incrementAndGet();
    }

    /**
     * Gives up one reference to the frame. The last one puts it back into the pool, and then another frame uses the memory. So never use the pixels after releasing your own reference. Works on any
     * thread.
     *
     * @throws IllegalStateException If the frame got released more often than it has references. That's not always noticed, because the call can also take away the reference of somebody else.
     */
    public final void release() {
        int left = this.references.decrementAndGet();
        if (left == 0) {
            this.pool.recycle(this);
        } else if (left < 0) {
            throw new IllegalStateException("Video frame got released too often");
        }
    }

}
