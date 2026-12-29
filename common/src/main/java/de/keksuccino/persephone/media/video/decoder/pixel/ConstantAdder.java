package de.keksuccino.persephone.media.video.decoder.pixel;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Adds the same value to several pixels and clips the results to 0..255. That's all that's left of an inverse transform with a single coefficient.
 */
public final class ConstantAdder {

    /** The sum of the lower 7 bits must not reach the next pixel, so larger values need several steps. */
    public static final int MAX_STEP = 127;
    /** Multiply with it to copy a number into all 8 bytes of a long. */
    public static final long EVERY_BYTE = 0x0101010101010101L;

    private ConstantAdder() {
    }

    /**
     * Adds the same value to all pixels of a block, and clips the results to 0..255.
     *
     * @param value Any number, negative ones make the pixels darker.
     * @param offset Index of the first pixel of the block.
     * @param width 4 or a multiple of 8.
     * @param height Has to be even if the width is 4, because two rows get processed at once then.
     */
    public static void addToBlock(int value, byte[] pixels, int offset, int stride, int width, int height) {
        long invert = value >> 31;
        for (int left = Math.min(Math.abs(value), 255); left > 0; left -= MAX_STEP) {
            long add = Math.min(left, MAX_STEP) * EVERY_BYTE;
            if (width == 4) {
                // Two rows at once
                for (int y = 0, row = offset; y < height; y += 2, row += 2 * stride) {
                    long source = ((int) INTS.get(pixels, row) & 0xFFFFFFFFL) | ((long) (int) INTS.get(pixels, row + stride) << 32);
                    long sum = addSaturated(source, add, invert);
                    INTS.set(pixels, row, (int) sum);
                    INTS.set(pixels, row + stride, (int) (sum >>> 32));
                }
            } else {
                for (int y = 0, row = offset; y < height; y++, row += stride) addToRow(add, invert, pixels, row, width);
            }
        }
    }

    /**
     * Adds the same value to all pixels of a row, and clips the results to 0..255.
     *
     * @param value Any number, negative ones make the pixels darker.
     * @param offset Index of the first pixel.
     * @param width A multiple of 8.
     */
    public static void addToRow(int value, byte[] pixels, int offset, int width) {
        long invert = value >> 31;
        for (int left = Math.min(Math.abs(value), 255); left > 0; left -= MAX_STEP) addToRow(Math.min(left, MAX_STEP) * EVERY_BYTE, invert, pixels, offset, width);
    }

    private static void addToRow(long add, long invert, byte[] pixels, int offset, int width) {
        for (int x = offset, end = offset + width; x < end; x += 8) LONGS.set(pixels, x, addSaturated((long) LONGS.get(pixels, x), add, invert));
    }

    /**
     * Adds the same value to 8 pixels.
     *
     * @param add The absolute value, 0 to {@link #MAX_STEP}, multiplied with {@link #EVERY_BYTE}.
     * @param invert -1 to subtract it, otherwise 0. Subtracting is the same as adding to the inverted pixels.
     */
    public static long addSaturated(long pixels, long add, long invert) {
        long source = pixels ^ invert;
        long sum = (source & 0x7F7F7F7F7F7F7F7FL) + add;
        long high = source & 0x8080808080808080L;
        long overflow = sum & high;
        return ((sum ^ high) | ((overflow << 1) - (overflow >>> 7))) ^ invert;
    }

}
