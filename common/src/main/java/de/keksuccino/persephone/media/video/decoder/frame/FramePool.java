package de.keksuccino.persephone.media.video.decoder.frame;

import de.keksuccino.persephone.media.video.decoder.VideoLimits;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;

/**
 * Reuses the memory of frames, so playing a video doesn't allocate several megabytes per frame. Every decoder has a pool of its own. {@link #acquire} returns a frame, and the last
 * {@link VideoFrame#release()} brings it back. All methods work on any thread.<br><br>
 *
 * All frames of a video sequence get the largest width and the largest height so far, because some videos change the size of their frames all the time. There is one exception: if a video mixes large
 * frames that are very wide with ones that are very tall, a size that fits both would need many times the memory of a single one. Then the pool starts over with the size of the frame that it needs
 * right now, and doesn't reuse the frames with the old size anymore.
 */
@ApiStatus.Internal
public final class FramePool<F extends VideoFrame> {

    /** Every single frame needs less than this, also with its alignment. */
    private static final int MAX_SHARED_PIXELS = 2 * VideoLimits.MAX_PIXELS;

    private final Factory<F> factory;
    /** The size of the memory of a frame is a multiple of this, minus 1. */
    private final int alignmentMask;
    private final ArrayDeque<F> free = new ArrayDeque<>();
    private int alignedWidth;
    private int alignedHeight;
    private int numPlanes;
    private boolean closed;

    /**
     * @param alignment The width and height of frames are multiples of this many luma pixels. Has to be a power of two, at least 16.
     */
    public FramePool(@NotNull Factory<F> factory, int alignment) {
        this.factory = factory;
        this.alignmentMask = alignment - 1;
    }

    /**
     * Returns a frame with memory for at least the given size. The caller owns one reference to it, and has to release it. Its pixels are leftovers of an older frame.
     *
     * @param width Size of the picture in luma pixels, gets rounded up to the alignment of the pool.
     * @param numPlanes 1 for monochrome video, otherwise 3.
     */
    @NotNull
    public synchronized F acquire(int width, int height, int numPlanes) {
        int alignedWidth = Math.max(this.alignedWidth, (width + this.alignmentMask) & ~this.alignmentMask);
        int alignedHeight = Math.max(this.alignedHeight, (height + this.alignmentMask) & ~this.alignmentMask);
        if ((alignedWidth * alignedHeight) > MAX_SHARED_PIXELS) {
            // A frame that is as wide as one frame and as tall as another one can need many times the memory of both
            alignedWidth = (width + this.alignmentMask) & ~this.alignmentMask;
            alignedHeight = (height + this.alignmentMask) & ~this.alignmentMask;
        }
        if ((alignedWidth != this.alignedWidth) || (alignedHeight != this.alignedHeight) || (numPlanes != this.numPlanes)) {
            this.free.clear();
            this.alignedWidth = alignedWidth;
            this.alignedHeight = alignedHeight;
            this.numPlanes = numPlanes;
        }
        F frame = this.free.pollFirst();
        if (frame == null) frame = this.factory.create(this, alignedWidth, alignedHeight, numPlanes);
        frame.start();
        return frame;
    }

    /**
     * Returns a frame with the same memory layout as another one, for a changed copy of it. The caller owns one reference to it. Unlike {@link #acquire(int, int, int)}, this never changes the size of
     * the frames of the pool, because the other frame can still belong to the video sequence before the current one.
     */
    @NotNull
    public synchronized F acquireLike(@NotNull F other) {
        F frame = other.fits(this.alignedWidth, this.alignedHeight, this.numPlanes) ? this.free.pollFirst() : null;
        if (frame == null) frame = this.factory.create(this, other.alignedWidth, other.alignedHeight, other.numPlanes);
        frame.start();
        return frame;
    }

    /**
     * Forgets the size of the frames so far. Has to get called when a new video sequence starts, because it can have a completely different size.
     */
    public synchronized void startSequence() {
        this.free.clear();
        this.alignedWidth = 0;
        this.alignedHeight = 0;
    }

    /**
     * Puts a frame back after its last reference got released. If the pool uses another size by now or got closed, the memory of the frame gets freed instead. Only for frames that the factory of this
     * pool created.
     */
    @SuppressWarnings("unchecked")
    synchronized void recycle(@NotNull VideoFrame frame) {
        frame.end();
        // First in, first out would touch cold memory, so the frame that got used last gets used first again
        if (!this.closed && frame.fits(this.alignedWidth, this.alignedHeight, this.numPlanes)) this.free.addFirst((F) frame);
    }

    /**
     * Frees all unused frames. Frames that are still in use get freed once they get released.
     */
    public synchronized void close() {
        this.closed = true;
        this.free.clear();
    }

    /**
     * Creates a frame, normally just a constructor.
     */
    @FunctionalInterface
    public interface Factory<F extends VideoFrame> {

        @NotNull
        F create(@NotNull FramePool<F> pool, int alignedWidth, int alignedHeight, int numPlanes);

    }

}
