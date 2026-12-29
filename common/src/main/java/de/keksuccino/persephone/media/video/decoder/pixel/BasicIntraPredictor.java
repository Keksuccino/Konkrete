package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The intra prediction modes that are the same in all codecs: DC, vertical and horizontal.<br>
 * {@code above} is the row above the block, {@code left} the column on its left, where the next pixel comes after {@code leftStep} bytes.
 */
public final class BasicIntraPredictor {

    private BasicIntraPredictor() {
    }

    /**
     * Sets all pixels of a block to the same value.
     *
     * @param offset Index of the first pixel of the block.
     * @param width 4, 8 or a multiple of 16.
     * @param value 0 to 255.
     */
    public static void fill(byte[] target, int offset, int stride, int width, int height, int value) {
        long pixels = value * IntraLanes.PIXELS;
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setInt(target, offset, (int) pixels);
            }
        } else if (width == 8) {
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setLong(target, offset, pixels);
            }
        } else {
            for (int y = 0; y < height; y++, offset += stride) {
                for (int x = 0; x < width; x += 16) {
                    IntraLanes.setLong(target, offset + x, pixels);
                    IntraLanes.setLong(target, offset + x + 8, pixels);
                }
            }
        }
    }

    /**
     * The value of all pixels of a block with DC_PRED: the average of the pixels above the block and on its left, or 128 if it has none of them. The width and the height have to be powers of two, and
     * one of them can be up to 4 times as large as the other one.
     *
     * @param width At least 4.
     * @param height At least 4.
     * @param haveAbove If false, {@code above} doesn't get read.
     * @param haveLeft If false, {@code left} doesn't get read.
     * @return 0 to 255, for {@link #fill}.
     */
    public static int dc(int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        int sum = 0;
        int count = 0;
        if (haveAbove) {
            sum = sumRow(above, aboveOffset, width);
            count = width;
        }
        if (haveLeft) {
            for (int y = 0; y < height; y += 4, leftOffset += leftStep << 2) {
                int leftOffset2 = leftOffset + (leftStep << 1);
                sum += (left[leftOffset] & 255) + (left[leftOffset + leftStep] & 255) + (left[leftOffset2] & 255) + (left[leftOffset2 + leftStep] & 255);
            }
            count += height;
        }
        if (count == 0) return 128;
        // The number of pixels is a power of two, or 3 or 5 times a power of two. Divisions by constants are a lot faster than normal ones.
        int shift = Integer.numberOfTrailingZeros(count);
        sum = (sum + (count >> 1)) >> shift;
        count >>= shift;
        if (count == 1) return sum;
        return (count == 3) ? (sum / 3) : (sum / 5);
    }

    private static int sumRow(byte[] pixels, int offset, int width) {
        if (width == 4) {
            int values = IntraLanes.getInt(pixels, offset);
            values = (values & 0x00FF00FF) + ((values >>> 8) & 0x00FF00FF);
            return (values & 0xFFFF) + (values >>> 16);
        }
        long sums = 0L;
        for (int x = 0; x < width; x += 8) {
            long values = IntraLanes.getLong(pixels, offset + x);
            sums += (values & IntraLanes.EVEN) + ((values >>> 8) & IntraLanes.EVEN);
        }
        // The highest lane of the product is the sum of all four lanes, at most 64 * 255
        return (int) ((sums * IntraLanes.LANES) >>> 48);
    }

    /**
     * V_PRED: fills every column of a block with the pixel above it.
     *
     * @param offset Index of the first pixel of the block.
     * @param width 4 or a multiple of 8.
     */
    public static void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset) {
        if (width == 4) {
            int pixels = IntraLanes.getInt(above, aboveOffset);
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setInt(target, offset, pixels);
            }
            return;
        }
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            for (int y = 0, position = offset + x; y < height; y++, position += stride) {
                IntraLanes.setLong(target, position, pixels);
            }
        }
    }

    /**
     * H_PRED: fills every row of a block with the pixel on its left.
     *
     * @param offset Index of the first pixel of the block.
     * @param width 4 or a multiple of 8.
     */
    public static void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep) {
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
                IntraLanes.setInt(target, offset, (left[leftOffset] & 255) * 0x01010101);
            }
            return;
        }
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            long pixels = (left[leftOffset] & 255) * IntraLanes.PIXELS;
            for (int x = 0; x < width; x += 8) {
                IntraLanes.setLong(target, offset + x, pixels);
            }
        }
    }

}
