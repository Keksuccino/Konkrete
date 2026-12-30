package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ResidualLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Adds the output of the column transforms to the prediction (the last step of section 8.7.2 of the specification) for 8-bit video, 8 columns at once. {@link ResidualLanes} explains the math.
 * {@link ShortResidualKernels} does it for pixels with 10 and 12 bits.<br><br>
 *
 * The residual has four longs per row in the format of {@link Lanes}, starting with the first row. Long {@code n} has the columns {@code n} and {@code n + 4}.<br><br>
 *
 * Nothing gets clamped in the loops. They only remember the few rows that need it, one bit per row, and leave them to a loop of their own. Even if the clamping never runs, the JIT compiler would
 * turn it into a method call, and a call inside of a loop makes it move all variables to the stack and back in every round.
 */
final class ResidualAdder {

    private ResidualAdder() {
    }

    /**
     * Adds the residual to 8 columns of a block.
     *
     * @param shift The block ends with Round2( , shift ): 5 for 8x8 pixels, 6 for larger blocks.
     */
    static void add(long[] residual, byte[] pixels, int offset, int stride, int height, int shift) {
        // Every shift needs its own loop, because it has to be a constant in there
        long clampedRows = (shift == 5) ? addRows(residual, pixels, offset, stride, height, 5) : addRows(residual, pixels, offset, stride, height, 6);
        if (clampedRows != 0L) addClamped(residual, 4, pixels, offset, stride, clampedRows, shift);
    }

    /**
     * Adds the same residual to every row of 8 columns.
     *
     * @param residual The four longs of a row.
     */
    static void addEqualRows(long[] residual, byte[] pixels, int offset, int stride, int height, int shift) {
        long even = residual[0] + (residual[2] << 16);
        long odd = residual[1] + (residual[3] << 16);
        long clampedRows = (shift == 5) ? addEqualRows(even, odd, pixels, offset, stride, height, 5) : addEqualRows(even, odd, pixels, offset, stride, height, 6);
        if (clampedRows != 0L) addClamped(residual, 0, pixels, offset, stride, clampedRows, shift);
    }

    /**
     * Adds the residual to a block with 4x4 pixels, which has the columns 0 and 2 in long 0 of a row, and the columns 1 and 3 in long 1. It ends with Round2( , 4 ).
     */
    static void addBlock4x4(long[] residual, byte[] pixels, int offset, int stride) {
        for (int row = 0; row < 16; row += 4, offset += stride) {
            // The columns 0 to 3 in the lanes of one long
            long lanes = residual[row] + (residual[row + 1] << 16);
            long source = IntraLanes.spread(IntraLanes.getInt(pixels, offset));
            long sum = ResidualLanes.addEven(lanes, source, 4);
            long result = ResidualLanes.isOutside(sum, 4) ? ResidualLanes.addClamped(lanes, source, 4) : ((sum >>> 4) & IntraLanes.EVEN);
            IntraLanes.setInt(pixels, offset, IntraLanes.pack(result));
        }
    }

    private static long addRows(long[] residual, byte[] pixels, int offset, int stride, int height, int shift) {
        long clampedRows = 0L;
        for (int y = 0, p = offset; y < height; y += 2, p += 2 * stride) {
            if (!addTwoRows(residual, y * 4, pixels, p, p + stride, shift)) clampedRows |= 3L << y;
        }
        return clampedRows;
    }

    private static long addEqualRows(long evenResidual, long oddResidual, byte[] pixels, int offset, int stride, int height, int shift) {
        long clampedRows = 0L;
        for (int y = 0, p = offset; y < height; y++, p += stride) {
            long source = (long) LONGS.get(pixels, p);
            long even = ResidualLanes.addEven(evenResidual, source, shift);
            long odd = ResidualLanes.addOdd(oddResidual, source, shift);
            if (ResidualLanes.isOutside(even | odd, shift)) {
                clampedRows |= 1L << y;
            } else {
                LONGS.set(pixels, p, ResidualLanes.pack(even, odd, shift));
            }
        }
        return clampedRows;
    }

    /**
     * Adds the residual to 8 pixels of two rows if none of them needs clamping.
     *
     * @param r Index of the residual of the first row.
     * @return False if there is a pixel that needs clamping. Both rows are still unchanged then.
     */
    private static boolean addTwoRows(long[] residual, int r, byte[] pixels, int first, int second, int shift) {
        long source0 = (long) LONGS.get(pixels, first);
        long source1 = (long) LONGS.get(pixels, second);
        long even0 = ResidualLanes.addEven(residual[r] + (residual[r + 2] << 16), source0, shift);
        long odd0 = ResidualLanes.addOdd(residual[r + 1] + (residual[r + 3] << 16), source0, shift);
        long even1 = ResidualLanes.addEven(residual[r + 4] + (residual[r + 6] << 16), source1, shift);
        long odd1 = ResidualLanes.addOdd(residual[r + 5] + (residual[r + 7] << 16), source1, shift);
        if (ResidualLanes.isOutside(even0 | odd0 | even1 | odd1, shift)) return false;
        LONGS.set(pixels, first, ResidualLanes.pack(even0, odd0, shift));
        LONGS.set(pixels, second, ResidualLanes.pack(even1, odd1, shift));
        return true;
    }

    private static void addClamped(long[] residual, int step, byte[] pixels, int offset, int stride, long rows, int shift) {
        for (; rows != 0L; rows &= rows - 1L) {
            int y = Long.numberOfTrailingZeros(rows);
            int r = y * step;
            int p = offset + (y * stride);
            LONGS.set(pixels, p, ResidualLanes.addClamped(residual[r] + (residual[r + 2] << 16), residual[r + 1] + (residual[r + 3] << 16), (long) LONGS.get(pixels, p), shift));
        }
    }

}
