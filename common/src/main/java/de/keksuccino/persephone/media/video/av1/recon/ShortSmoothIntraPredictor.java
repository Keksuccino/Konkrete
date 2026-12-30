package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The smooth intra prediction modes (section 7.11.2.6 of the specification) for pixels with 10 and 12 bits. {@link SmoothIntraPredictor} does it for pixels with one byte.<br>
 * {@code above} is the row above the block, {@code left} the column on its left, where the next pixel comes after {@code leftStep} bytes.<br><br>
 *
 * All methods interpolate between two pixels A and B with a weight, {@code A * weight + B * (256 - weight)}. That's up to 20 bits, but a lane only has 16. So every pixel gets split into
 * {@code 32 * high + low}, and both parts get interpolated on their own as {@code (A - B) * weight + B * 256}. With 12 bits per pixel, {@code high} is up to 127 and {@code low} up to 31, so the results are
 * up to 32512 and 7936. The 5 lowest bits of {@code 32 * high + low + rounding} only depend on the low part, and everything that comes out of this class gets shifted by more than that. So
 * {@code high + ((low + rounding) >> 5)} gives exactly the same result with the rest of the shift.
 */
final class ShortSmoothIntraPredictor {

    /** The weights of rows with 4 to 64 pixels, in the four lanes of {@link ShortLanes}. The weights of a size start at the index {@code size / 4 - 1}. */
    private static final long[] ROW_WEIGHTS = createRowWeights();

    /** How many bits of a pixel belong to its low part. */
    private static final int LOW_BITS = 5;
    private static final int LOW_MASK = (1 << LOW_BITS) - 1;
    private static final long HIGH_LANES = 0x7F * ShortLanes.LANES;
    private static final long LOW_LANES = LOW_MASK * ShortLanes.LANES;
    /** What stays in a lane after a shift by {@link #LOW_BITS}. */
    private static final long SHIFTED_LANES = (0xFFFF >> LOW_BITS) * ShortLanes.LANES;
    /** All bits that a result can have. */
    private static final long PIXELS = 0x0FFF * ShortLanes.LANES;

    private ShortSmoothIntraPredictor() {
    }

    private static long[] createRowWeights() {
        long[] weights = new long[31];
        for (int size = 4; size <= 64; size *= 2) {
            for (int x = 0; x < size; x++) {
                weights[(size >> 2) - 1 + (x >> 2)] |= (long) SmoothIntraPredictor.WEIGHTS[size - 4 + x] << ((x & 3) << 4);
            }
        }
        return weights;
    }

    /**
     * SMOOTH_PRED: the average of the vertical and the horizontal interpolation. The sum of both high parts, the low parts and the rounding is at most 65528, so it still fits into a lane.
     */
    static void smooth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int bottomLeft = ShortLanes.getPixel(left, leftOffset + ((height - 1) * leftStep));
        int topRight = ShortLanes.getPixel(above, aboveOffset + ((width - 1) << 1));
        int bottomHigh = bottomLeft >> LOW_BITS;
        int bottomLow = bottomLeft & LOW_MASK;
        int rightHigh = topRight >> LOW_BITS;
        int rightLow = topRight & LOW_MASK;
        long highSum = ((bottomHigh + rightHigh) << 8) * ShortLanes.LANES;
        long lowSum = (((bottomLow + rightLow) << 8) + 256) * ShortLanes.LANES;
        short[] weights = SmoothIntraPredictor.WEIGHTS;
        int firstWeight = height - 4;
        for (int x = 0; x < width; x += 4) {
            long pixels = ShortLanes.getRow(above, aboveOffset + (x << 1));
            long highDifference = ((pixels >>> LOW_BITS) & HIGH_LANES) - (bottomHigh * ShortLanes.LANES);
            long lowDifference = (pixels & LOW_LANES) - (bottomLow * ShortLanes.LANES);
            long rowWeights = ROW_WEIGHTS[(width >> 2) - 1 + (x >> 2)];
            for (int y = 0, position = offset + (x << 1), leftPosition = leftOffset; y < height; y++, position += stride, leftPosition += leftStep) {
                long weight = weights[firstWeight + y];
                int pixel = ShortLanes.getPixel(left, leftPosition);
                long high = (highDifference * weight) + (rowWeights * ((pixel >> LOW_BITS) - rightHigh)) + highSum;
                long low = (lowDifference * weight) + (rowWeights * ((pixel & LOW_MASK) - rightLow)) + lowSum;
                ShortLanes.setRow(target, position, ((high + ((low >>> LOW_BITS) & SHIFTED_LANES)) >>> (9 - LOW_BITS)) & PIXELS);
            }
        }
    }

    /**
     * SMOOTH_V_PRED: interpolates between the row above and the pixel at the bottom left.
     */
    static void smoothVertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int bottomLeft = ShortLanes.getPixel(left, leftOffset + ((height - 1) * leftStep));
        long bottomHigh = (bottomLeft >> LOW_BITS) * ShortLanes.LANES;
        long bottomLow = (bottomLeft & LOW_MASK) * ShortLanes.LANES;
        long highSum = bottomHigh << 8;
        long lowSum = (bottomLow << 8) + (128 * ShortLanes.LANES);
        short[] weights = SmoothIntraPredictor.WEIGHTS;
        int firstWeight = height - 4;
        for (int x = 0; x < (width << 1); x += 8) {
            long pixels = ShortLanes.getRow(above, aboveOffset + x);
            long highDifference = ((pixels >>> LOW_BITS) & HIGH_LANES) - bottomHigh;
            long lowDifference = (pixels & LOW_LANES) - bottomLow;
            for (int y = 0, position = offset + x; y < height; y++, position += stride) {
                long weight = weights[firstWeight + y];
                ShortLanes.setRow(target, position, combine((highDifference * weight) + highSum, (lowDifference * weight) + lowSum));
            }
        }
    }

    /**
     * SMOOTH_H_PRED: interpolates between the column on the left and the pixel at the top right.
     */
    static void smoothHorizontal(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int topRight = ShortLanes.getPixel(above, aboveOffset + ((width - 1) << 1));
        int rightHigh = topRight >> LOW_BITS;
        int rightLow = topRight & LOW_MASK;
        long highSum = (rightHigh << 8) * ShortLanes.LANES;
        long lowSum = ((rightLow << 8) + 128) * ShortLanes.LANES;
        int firstWeights = (width >> 2) - 1;
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            int pixel = ShortLanes.getPixel(left, leftOffset);
            long highDifference = (pixel >> LOW_BITS) - rightHigh;
            long lowDifference = (pixel & LOW_MASK) - rightLow;
            for (int i = 0; i < (width >> 2); i++) {
                long rowWeights = ROW_WEIGHTS[firstWeights + i];
                ShortLanes.setRow(target, offset + (i << 3), combine((rowWeights * highDifference) + highSum, (rowWeights * lowDifference) + lowSum));
            }
        }
    }

    /** Joins the interpolated high and low parts, and shifts them by 8. The rounding is already part of the low ones. */
    private static long combine(long high, long low) {
        return ((high + ((low >>> LOW_BITS) & SHIFTED_LANES)) >>> (8 - LOW_BITS)) & PIXELS;
    }

}
