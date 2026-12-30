package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * Adds the same value to several pixels with 10 to 12 bits and clips the results. That's all that's left of an inverse transform with a single coefficient. {@link ConstantAdder} does it for pixels with one
 * byte.
 */
public final class ShortConstantAdder {

    private ShortConstantAdder() {
    }

    /**
     * Adds the same value to all pixels of a block, and clips the results.
     *
     * @param value Any number, negative ones make the pixels darker.
     * @param offset Index of the first byte of the block.
     * @param width A multiple of 4, in pixels.
     * @param maximum The highest value of a pixel, for example 1023 with 10 bits.
     */
    public static void addToBlock(int value, byte[] pixels, int offset, int stride, int width, int height, int maximum) {
        if (value > 0) {
            long add = increase(value, maximum);
            for (int y = 0, row = offset; y < height; y++, row += stride) increaseRow(add, pixels, row, width, maximum * ShortLanes.LANES);
        } else if (value < 0) {
            long subtract = decrease(value, maximum);
            for (int y = 0, row = offset; y < height; y++, row += stride) decreaseRow(subtract, pixels, row, width);
        }
    }

    /**
     * Adds the same value to all pixels of a row, and clips the results. The parameters are the same as the ones of {@link #addToBlock}.
     */
    public static void addToRow(int value, byte[] pixels, int offset, int width, int maximum) {
        if (value > 0) {
            increaseRow(increase(value, maximum), pixels, offset, width, maximum * ShortLanes.LANES);
        } else if (value < 0) {
            decreaseRow(decrease(value, maximum), pixels, offset, width);
        }
    }

    /** What {@link #increaseRow} adds: the value, and as much that every sum above the maximum reaches the top bit of its lane. */
    private static long increase(int value, int maximum) {
        return (Math.min(value, maximum) + (0x7FFF - maximum)) * ShortLanes.LANES;
    }

    private static long decrease(int value, int maximum) {
        return -Math.max(value, -maximum) * ShortLanes.LANES;
    }

    private static void increaseRow(long add, byte[] pixels, int offset, int width, long maximum) {
        for (int p = offset, end = offset + (width << 1); p < end; p += 8) {
            long sums = ShortLanes.getRow(pixels, p) + add;
            // In lanes without the top bit, everything above the pixel is only what got added for reaching that bit
            ShortLanes.setRow(pixels, p, (sums | ShortLanes.mask(sums & ShortLanes.TOP_BITS)) & maximum);
        }
    }

    private static void decreaseRow(long subtract, byte[] pixels, int offset, int width) {
        for (int p = offset, end = offset + (width << 1); p < end; p += 8) {
            // The top bit only stays if the result isn't negative
            long differences = (ShortLanes.getRow(pixels, p) | ShortLanes.TOP_BITS) - subtract;
            ShortLanes.setRow(pixels, p, differences & ShortLanes.mask(differences & ShortLanes.TOP_BITS));
        }
    }

}
