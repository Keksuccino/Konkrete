package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;

/**
 * Reuses the memory of images. Nobody has to give it back: every buffer knows the last frame that showed it, and gets free as soon as the second frame after that starts. The frames are just numbers that go up by one.
 */
public final class PixelPool {

    /** Free memory that nobody wanted for this many frames gets released. */
    private static final int MAX_UNUSED_FRAMES = 120;
    /** Smaller buffers aren't worth it. */
    private static final int MIN_SIZE = 4096;

    private final ArrayList<Buffer> buffers = new ArrayList<>();

    /**
     * Returns memory for at least this many pixels, with leftovers in it.
     *
     * @param frame The current frame. If later frames show the same pixels again, set {@link Buffer#lastFrame} to them.
     */
    @NotNull
    public Buffer acquire(int size, long frame) {
        Buffer best = null;
        for (int i = this.buffers.size() - 1; i >= 0; i--) {
            Buffer buffer = this.buffers.get(i);
            if (buffer.lastFrame > (frame - 2L)) continue;
            // Buffers that are much too large stay free for something that needs them
            if ((buffer.pixels.length >= size) && ((buffer.pixels.length >> 2) <= Math.max(size, MIN_SIZE)) && ((best == null) || (buffer.pixels.length < best.pixels.length))) best = buffer;
        }
        if (best == null) {
            best = new Buffer(new int[roundUp(size)]);
            this.buffers.add(best);
        }
        best.lastFrame = frame;
        return best;
    }

    /**
     * Frees the memory that no image needed in the last 120 frames. Has to be called once per frame, otherwise the memory of the largest images stays forever.
     *
     * @param frame The current frame.
     */
    public void releaseUnused(long frame) {
        for (int i = this.buffers.size() - 1; i >= 0; i--) {
            if (this.buffers.get(i).lastFrame < (frame - MAX_UNUSED_FRAMES)) this.buffers.remove(i);
        }
    }

    /**
     * Images that grow slowly shouldn't need new memory for every step, so there are only four sizes between two powers of two.
     */
    private static int roundUp(int size) {
        if (size <= MIN_SIZE) return MIN_SIZE;
        int step = Integer.highestOneBit(size - 1) >> 2;
        return (int) Math.min(Integer.MAX_VALUE - 8, ((size + (long) step - 1L) / step) * step);
    }

    /**
     * The memory of one image.
     */
    public static final class Buffer {

        /** Can be longer than the image. The pixels behind it are leftovers. */
        public final int @NotNull [] pixels;
        /**
         * The number of the last frame that shows the image in this buffer. If another frame shows it again without drawing it, set this to the number of that frame. Otherwise, a new image can
         * overwrite the pixels two frames later, while they are still visible.
         */
        public long lastFrame;

        private Buffer(int[] pixels) {
            this.pixels = pixels;
        }

    }

}
