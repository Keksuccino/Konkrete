package de.keksuccino.persephone.media.video.decoder.frame;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The pixels of a decoded frame. Codecs extend it with everything that later frames need when they use it as a reference. Frames get pooled, see {@link FramePool}.<br><br>
 *
 * Every plane is one byte array with one byte per pixel. Pixel {@code (x, y)} of a plane is at {@code ORIGIN + y * strides[plane] + x}, see {@link #ORIGIN}. The width and
 * height of the memory are multiples of the largest block of the codec, so blocks may reach over the edge of the picture. Between two rows there are at least
 * {@link #ROW_SLACK} unused bytes, half of them in front of a row and half of them behind it, and the array ends at least 64 bytes after the last row. So code that reads 8
 * bytes at once can read a few bytes over the start and the end of a row, but it never gets useful pixels there. Never write into them.
 */
public class VideoFrame {

    public static final int ROW_SLACK = 64;
    /** Array index of the first pixel of every plane. */
    public static final int ORIGIN = ROW_SLACK / 2;
    /** Value of {@link #finishedRows} for frames that are completely done. */
    public static final int ALL_ROWS = Integer.MAX_VALUE;

    /** Width and height of the memory of the luma plane. */
    public final int alignedWidth;
    public final int alignedHeight;
    public final int numPlanes;
    /** Y, U and V. The chroma planes of monochrome video are empty arrays. */
    public final byte[][] planes = new byte[3][];
    public final int[] strides = new int[3];

    /**
     * How many rows of luma pixels are completely finished, counted from the top. Other frames may read them (and the chroma rows that belong to them). It gets written
     * after the pixels, so reading it makes the pixels visible to the reading thread.
     */
    @ApiStatus.Internal
    public volatile int finishedRows;
    /** If the whole data of the frame got parsed, so everything that parsing later frames needs is complete. Gets written after it, like {@link #finishedRows}. */
    @ApiStatus.Internal
    public volatile boolean parsed;
    /** If decoding the frame failed. Its pixels are unusable then, and the frames that need it fail too. */
    @ApiStatus.Internal
    public volatile boolean failed;
    private final AtomicInteger references = new AtomicInteger();
    @NotNull
    private final FramePool<?> pool;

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
     * Gets called when the frame leaves the pool.
     */
    @ApiStatus.Internal
    protected void start() {
        this.references.set(1);
        this.finishedRows = 0;
        this.parsed = false;
        this.failed = false;
    }

    /**
     * Gets called when nobody uses the frame anymore. Large arrays should stay for the next use, but nothing that keeps other frames alive.
     */
    @ApiStatus.Internal
    protected void end() {
    }

    public final boolean isFinished() {
        return this.finishedRows == ALL_ROWS;
    }

    /**
     * Keeps the frame from going back to the pool until {@link #release()} gets called once more.
     */
    public final void retain() {
        this.references.incrementAndGet();
    }

    /**
     * Gives up one reference to the frame. The last one puts it back into the pool.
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
