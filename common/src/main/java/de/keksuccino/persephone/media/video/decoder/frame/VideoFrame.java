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
 * Every plane is one byte array. The {@link #format} tells how many bytes a pixel has and how large the chroma planes are. {@link #getPixel} reads any pixel of any format. That's fine for a few of them, but
 * code that goes through whole pictures should calculate the index on its own. All of these numbers count bytes, and not pixels:
 * <pre>{@code
 * PixelFormat format = frame.format;
 * int row = VideoFrame.ORIGIN + ((y >> format.shiftY(plane)) * frame.strides[plane]);
 * int index = row + ((x >> format.shiftX(plane)) << format.pixelShift());
 * }</pre>
 * The memory is larger than the picture. Only the {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#width} and
 * {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#height} tell how much of it is visible. Everything on the right of that and below it is useless, like leftovers of older
 * frames.<br><br>
 *
 * <b>For decoders:</b> The width and height of the memory are multiples of the largest block of the codec, so blocks may reach over the edge of the picture. Between two rows there are at least
 * {@link #ROW_SLACK} unused bytes, there are {@link #ORIGIN} of them in front of the first row, and at least {@link #ROW_SLACK} behind the last one. So code that reads several pixels at once can read a few
 * bytes over the start and the end of a row, but it never gets useful pixels there. Never write into these unused bytes.<br><br>
 *
 * Frames get reused, see {@link FramePool}. Everything that keeps a frame owns one reference to it, and has to give it back with {@link #release()}. {@link #retain()} makes another one.
 */
public class VideoFrame {

    /** The smallest number of unused bytes between two rows of a plane, no matter how many bytes a pixel has. */
    public static final int ROW_SLACK = 64;
    /**
     * Array index of the first byte of the first pixel of every plane. An array normally has a header of 16 bytes in the memory and starts at a cache line if it's large, so this is the start of the next line.
     */
    public static final int ORIGIN = 48;
    /** Number of bytes that processors move between the memory and their caches at once. */
    private static final int CACHE_LINE = 64;
    /** Value of {@link #finishedRows} for frames that are completely done, no matter if decoding them worked or failed. */
    public static final int ALL_ROWS = Integer.MAX_VALUE;

    /** Width of the memory of the luma plane. The picture itself can be smaller, see the description of this class. */
    public final int alignedWidth;
    /** Height of the memory of the luma plane. The picture itself can be smaller, see the description of this class. */
    public final int alignedHeight;
    /** How the pixels are stored. */
    @NotNull
    public final PixelFormat format;
    /** 1 for monochrome video, otherwise 3. The same as {@link PixelFormat#numPlanes()}. */
    public final int numPlanes;
    /** Y, U and V. The chroma planes of monochrome video are empty arrays. */
    public final byte[][] planes = new byte[3][];
    /** The distance between the starts of two rows in bytes, for every plane. It's always larger than the rows of the picture. */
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
    /**
     * If all pixels are exactly the ones that the specification of the codec wants. It's false if the decoder left out something because of a {@link de.keksuccino.persephone.media.video.decoder.Degradation}, for this frame or for
     * one that it needs, so it stays false until the next key frame. Doesn't change anymore once the workers have the frame.
     */
    public boolean exact;
    private final AtomicInteger references = new AtomicInteger();
    @NotNull
    private final FramePool<?> pool;

    /**
     * Allocates the memory of a frame. Only for the {@link FramePool.Factory factory} of a pool, all others get their frames from {@link FramePool#acquire}.
     */
    public VideoFrame(@NotNull FramePool<?> pool, int alignedWidth, int alignedHeight, @NotNull PixelFormat format) {
        this.pool = pool;
        this.alignedWidth = alignedWidth;
        this.alignedHeight = alignedHeight;
        this.format = format;
        this.numPlanes = format.numPlanes();
        for (int plane = 0; plane < 3; plane++) {
            this.strides[plane] = createStride((alignedWidth >> format.shiftX(plane)) << format.pixelShift());
            this.planes[plane] = (plane < this.numPlanes) ? new byte[ORIGIN + (this.strides[plane] * (alignedHeight >> format.shiftY(plane))) + ROW_SLACK] : new byte[0];
        }
    }

    /**
     * Every row starts at a cache line, so a block of pixels touches as few of them as possible. The number of lines per row is odd, because caches can only keep a few lines whose addresses have the same lower
     * bits. With a power of two, all rows of a block would compete for the same places.
     */
    private static int createStride(int rowBytes) {
        int lines = (rowBytes + ROW_SLACK + CACHE_LINE - 1) / CACHE_LINE;
        return (lines | 1) * CACHE_LINE;
    }

    final boolean fits(int alignedWidth, int alignedHeight, @NotNull PixelFormat format) {
        return (this.alignedWidth == alignedWidth) && (this.alignedHeight == alignedHeight) && this.format.equals(format);
    }

    /**
     * How much memory the pixels need, with everything that isn't visible.
     */
    public final long getBytes() {
        long bytes = 0L;
        for (byte[] plane : this.planes) bytes += plane.length;
        return bytes;
    }

    /**
     * Reads a single pixel. It's a bit slow, because it looks at the format every time.
     *
     * @param x Position in the plane, which can be smaller than the picture.
     * @return From 0 to {@link PixelFormat#maxValue()}.
     */
    public final int getPixel(int plane, int x, int y) {
        byte[] pixels = this.planes[plane];
        int row = ORIGIN + (y * this.strides[plane]);
        if (this.format.pixelShift() == 0) return pixels[row + x] & 0xFF;
        return (pixels[row + (2 * x)] & 0xFF) | ((pixels[row + (2 * x) + 1] & 0xFF) << 8);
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
