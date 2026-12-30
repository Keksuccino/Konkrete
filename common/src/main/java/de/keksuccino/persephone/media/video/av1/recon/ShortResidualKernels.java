package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.InverseWalshHadamard;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortConstantAdder;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortResidualLanes;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel. They add four pixels at once, in the lanes of {@link ShortLanes}.<br><br>
 *
 * <b>How it works with 10 bits:</b> the residual isn't shifted yet, and {@code Round2(residual, 4) + pixel} is the same as {@code (residual + 8 + (pixel << 4)) >> 4}. The residual has 16 bits. If the result
 * is a pixel from 0 to 1023, the sum before the shift only has 14 bits. All other sums are between -32760 and 49143, so they have at least one of the two bits above. They can disturb the lanes above
 * them, but the lowest one of them always gets found, and then all four pixels get calculated again with {@link #addClamped}.<br>
 * With 12 bits, there are no free bits in a lane, and the residual has 18 bits. {@link ShortResidualLanes} shifts it first. That's slower, but works for everything.
 */
final class ShortResidualKernels extends InverseTransform {

    /** Two longs with the columns n and n + 2 make four pixels in their normal order. */
    private static final int PAIR_DISTANCE = 2;
    private static final long ROUNDING = (1L << (SHIFT - 1)) * ShortLanes.LANES;
    // Only for 10 bits
    private static final long MAXIMUM = 1023 * ShortLanes.LANES;
    /** The bits of a sum that are only set if it isn't the one of a pixel. */
    private static final long OUTSIDE = 0xC000 * ShortLanes.LANES;

    private final int bitDepth;
    /** The highest value of a pixel. */
    private final int maximum;
    private final int[] lossless = new int[16];

    /**
     * @param bitDepth 10 or 12.
     */
    ShortResidualKernels(int bitDepth) {
        super(bitDepth, PAIR_DISTANCE);
        this.bitDepth = bitDepth;
        this.maximum = (1 << bitDepth) - 1;
    }

    @Override
    void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        InverseWalshHadamard.addShorts(this.lossless, commands, position, count, pixels, offset, stride, this.bitDepth);
    }

    @Override
    void addToPixel(int value, byte[] pixels, int offset, int x) {
        int pixel = offset + (x << 1);
        ShortLanes.setPixel(pixels, pixel, Math.max(0, Math.min(ShortLanes.getPixel(pixels, pixel) + value, this.maximum)));
    }

    @Override
    void addToBlock(int value, byte[] pixels, int offset, int stride, int width, int height) {
        ShortConstantAdder.addToBlock(value, pixels, offset, stride, width, height, this.maximum);
    }

    @Override
    void addToRow(int value, byte[] pixels, int offset, int width) {
        ShortConstantAdder.addToRow(value, pixels, offset, width, this.maximum);
    }

    // The loops don't clamp anything. They only remember the few rows that need it, one bit per row, and leave them to a loop of their own. Even if the clamping never runs, HotSpot would compile it to a
    // method call, and a call inside of a loop makes it move all variables to the stack and back in every round.

    @Override
    void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height) {
        offset += column << 1;
        if (this.bitDepth > 10) {
            addDeep(residual, 0, 4, pixels, offset, stride, height, this.maximum);
            addDeep(residual, 2, 4, pixels, offset + 8, stride, height, this.maximum);
            return;
        }
        long clampedRows = 0L;
        for (int y = 0, r = 0, p = offset; y < height; y++, r += 4, p += stride) {
            long left = residual[r] + (residual[r + 1] << 16) + ROUNDING + (ShortLanes.getRow(pixels, p) << SHIFT);
            long right = residual[r + 2] + (residual[r + 3] << 16) + ROUNDING + (ShortLanes.getRow(pixels, p + 8) << SHIFT);
            if (((left | right) & OUTSIDE) == 0L) {
                ShortLanes.setRow(pixels, p, (left >>> SHIFT) & MAXIMUM);
                ShortLanes.setRow(pixels, p + 8, (right >>> SHIFT) & MAXIMUM);
            } else {
                clampedRows |= 1L << y;
            }
        }
        if (clampedRows != 0L) addClampedColumns(residual, 4, pixels, offset, stride, clampedRows);
    }

    @Override
    void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height) {
        offset += column << 1;
        if (this.bitDepth > 10) {
            addDeep(residual, 0, 0, pixels, offset, stride, height, this.maximum);
            addDeep(residual, 2, 0, pixels, offset + 8, stride, height, this.maximum);
            return;
        }
        long leftResidual = residual[0] + (residual[1] << 16) + ROUNDING;
        long rightResidual = residual[2] + (residual[3] << 16) + ROUNDING;
        long clampedRows = 0L;
        for (int y = 0, p = offset; y < height; y++, p += stride) {
            long left = leftResidual + (ShortLanes.getRow(pixels, p) << SHIFT);
            long right = rightResidual + (ShortLanes.getRow(pixels, p + 8) << SHIFT);
            if (((left | right) & OUTSIDE) == 0L) {
                ShortLanes.setRow(pixels, p, (left >>> SHIFT) & MAXIMUM);
                ShortLanes.setRow(pixels, p + 8, (right >>> SHIFT) & MAXIMUM);
            } else {
                clampedRows |= 1L << y;
            }
        }
        if (clampedRows != 0L) addClampedColumns(residual, 0, pixels, offset, stride, clampedRows);
    }

    @Override
    void addColumns4(long[] residual, int step, byte[] pixels, int offset, int stride, int height) {
        if (this.bitDepth > 10) {
            addDeep(residual, 0, step, pixels, offset, stride, height, this.maximum);
            return;
        }
        long clampedRows = 0L;
        for (int y = 0, r = 0, p = offset; y < height; y++, r += step, p += stride) {
            long sum = residual[r] + (residual[r + 1] << 16) + ROUNDING + (ShortLanes.getRow(pixels, p) << SHIFT);
            if ((sum & OUTSIDE) == 0L) {
                ShortLanes.setRow(pixels, p, (sum >>> SHIFT) & MAXIMUM);
            } else {
                clampedRows |= 1L << y;
            }
        }
        for (; clampedRows != 0L; clampedRows &= clampedRows - 1L) {
            int y = Long.numberOfTrailingZeros(clampedRows);
            int r = y * step;
            addClamped(residual[r] + (residual[r + 1] << 16), pixels, offset + (y * stride));
        }
    }

    private static void addClampedColumns(long[] residual, int step, byte[] pixels, int offset, int stride, long rows) {
        for (; rows != 0L; rows &= rows - 1L) {
            int y = Long.numberOfTrailingZeros(rows);
            int r = y * step;
            int p = offset + (y * stride);
            addClamped(residual[r] + (residual[r + 1] << 16), pixels, p);
            addClamped(residual[r + 2] + (residual[r + 3] << 16), pixels, p + 8);
        }
    }

    /**
     * Adds any residual with 16 bits to four pixels with 10 bits. A negative one takes 1 from the lane above it.
     */
    private static void addClamped(long residual, byte[] pixels, int offset) {
        // All lanes are positive with the bias. The largest values have no space for the rounding, so the last bit that gets shifted out is added afterwards.
        long biased = residual + ShortLanes.TOP_BITS;
        long rounded = ((biased >>> SHIFT) & ((0xFFFF >> SHIFT) * ShortLanes.LANES)) + ((biased >>> (SHIFT - 1)) & ShortLanes.LANES);
        // The bias is smaller after the shift, this makes it 0x8000 again
        long sums = rounded + ((0x8000 - (0x8000 >> SHIFT)) * ShortLanes.LANES) + ShortLanes.getRow(pixels, offset);
        ShortLanes.setRow(pixels, offset, ShortLanes.clamp(sums, MAXIMUM));
    }

    /**
     * Adds the residual to 4 columns of pixels with any bit depth.
     *
     * @param first Index of the first of the two longs with the residual of the first row.
     * @param step Distance to the next row in the residual.
     */
    private static void addDeep(long[] residual, int first, int step, byte[] pixels, int offset, int stride, int height, int maximum) {
        long bias = ShortResidualLanes.bias(SHIFT);
        for (int y = 0, r = first, p = offset; y < height; y++, r += step, p += stride) {
            ShortLanes.setRow(pixels, p, ShortResidualLanes.add(ShortResidualLanes.pack(residual[r], residual[r + 1], bias, SHIFT), ShortLanes.getRow(pixels, p), maximum * ShortLanes.LANES));
        }
    }

}
