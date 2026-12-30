package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The intra prediction modes that are the same in all codecs, for pixels with 10 to 12 bits: DC, vertical and horizontal. {@link BasicIntraPredictor} has them for pixels with one byte.<br>
 * {@code above} is the row above the block, {@code left} the column on its left, where the next pixel comes after {@code leftStep} bytes. Offsets and strides count bytes too, but sizes count pixels.
 */
public final class ShortBasicIntraPredictor {

    private ShortBasicIntraPredictor() {
    }

    /**
     * Sets all pixels of a block to the same value.
     *
     * @param offset Index of the first byte of the block.
     * @param width 4 or a multiple of 8.
     */
    public static void fill(byte[] target, int offset, int stride, int width, int height, int value) {
        long pixels = value * ShortLanes.LANES;
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride) {
                ShortLanes.setRow(target, offset, pixels);
            }
            return;
        }
        for (int y = 0; y < height; y++, offset += stride) {
            for (int x = 0; x < (width << 1); x += 16) {
                ShortLanes.setRow(target, offset + x, pixels);
                ShortLanes.setRow(target, offset + x + 8, pixels);
            }
        }
    }

    /**
     * The value of all pixels of a block with DC_PRED: the average of the pixels above the block and on its left, or the middle of the brightness range if it has none of them. The width and the height
     * have to be powers of two up to 64, and one of them can be up to 4 times as large as the other one.
     *
     * @param width At least 4.
     * @param height At least 4.
     * @param haveAbove If false, {@code above} doesn't get read.
     * @param haveLeft If false, {@code left} doesn't get read.
     * @param bitDepth Bits per pixel.
     */
    public static int dc(int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft, int bitDepth) {
        int sum = 0;
        int count = 0;
        if (haveAbove) {
            sum = sumRow(above, aboveOffset, width);
            count = width;
        }
        if (haveLeft) {
            for (int y = 0; y < height; y += 4, leftOffset += leftStep << 2) {
                int leftOffset2 = leftOffset + (leftStep << 1);
                sum += ShortLanes.getPixel(left, leftOffset) + ShortLanes.getPixel(left, leftOffset + leftStep) + ShortLanes.getPixel(left, leftOffset2) + ShortLanes.getPixel(left, leftOffset2 + leftStep);
            }
            count += height;
        }
        if (count == 0) return 1 << (bitDepth - 1);
        // The number of pixels is a power of two, or 3 or 5 times a power of two. Divisions by constants are a lot faster than normal ones.
        int shift = Integer.numberOfTrailingZeros(count);
        sum = (sum + (count >> 1)) >> shift;
        count >>= shift;
        if (count == 1) return sum;
        return (count == 3) ? (sum / 3) : (sum / 5);
    }

    private static int sumRow(byte[] pixels, int offset, int width) {
        // A row has up to 16 times 4 pixels. The sums of 16 pixels with 12 bits just fit into a lane.
        long sums = 0L;
        for (int x = 0; x < (width << 1); x += 8) {
            sums += ShortLanes.getRow(pixels, offset + x);
        }
        sums = (sums & ShortLanes.EVEN_LANES) + ((sums >>> 16) & ShortLanes.EVEN_LANES);
        return (int) (sums + (sums >>> 32));
    }

    /**
     * V_PRED: fills every column of a block with the pixel above it.
     *
     * @param offset Index of the first byte of the block.
     * @param width A multiple of 4.
     */
    public static void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset) {
        for (int x = 0; x < (width << 1); x += 8) {
            long pixels = ShortLanes.getRow(above, aboveOffset + x);
            for (int y = 0, position = offset + x; y < height; y++, position += stride) {
                ShortLanes.setRow(target, position, pixels);
            }
        }
    }

    /**
     * H_PRED: fills every row of a block with the pixel on its left.
     *
     * @param offset Index of the first byte of the block.
     * @param width A multiple of 4.
     */
    public static void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep) {
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            long pixels = ShortLanes.getPixel(left, leftOffset) * ShortLanes.LANES;
            for (int x = 0; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, pixels);
            }
        }
    }

}
