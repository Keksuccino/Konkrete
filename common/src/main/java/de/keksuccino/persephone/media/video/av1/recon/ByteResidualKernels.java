package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ConstantAdder;
import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.InverseWalshHadamard;
import de.keksuccino.persephone.media.video.decoder.pixel.ResidualLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The kernels for 8-bit video, with one byte per pixel. They add 8 pixels at once. {@link ResidualLanes} explains the math.
 */
final class ByteResidualKernels extends InverseTransform {

    /** Splitting 8 pixels into even and odd ones needs no shuffling if a long has the columns n and n + 4. */
    private static final int PAIR_DISTANCE = 4;

    private final int[] lossless = new int[16];

    ByteResidualKernels() {
        super(8, PAIR_DISTANCE);
    }

    @Override
    void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        InverseWalshHadamard.add(this.lossless, commands, position, count, pixels, offset, stride);
    }

    @Override
    void addToPixel(int value, byte[] pixels, int offset, int x) {
        pixels[offset + x] = (byte) Math.max(0, Math.min((pixels[offset + x] & 0xFF) + value, 255));
    }

    @Override
    void addToBlock(int value, byte[] pixels, int offset, int stride, int width, int height) {
        ConstantAdder.addToBlock(value, pixels, offset, stride, width, height);
    }

    @Override
    void addToRow(int value, byte[] pixels, int offset, int width) {
        ConstantAdder.addToRow(value, pixels, offset, width);
    }

    // The methods below don't clamp anything in their loops. They only remember the few rows that need it, one bit per row, and leave them to a loop of their own. Even if the
    // clamping never runs, HotSpot would compile it to a method call, and a call inside of a loop makes it move all variables to the stack and back in every round.

    /**
     * {@inheritDoc}<br><br>
     *
     * One round of the loop has 4 rows, but only 2 of them are calculated at once, because processors with 16 registers can't keep more values. More than 325 bytes of bytecode
     * also keep HotSpot from inlining this method. As a part of the large methods that call it, the loop would be a lot slower.
     */
    @Override
    void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height) {
        offset += column;
        long clampedRows = 0L;
        for (int y = 0, r = 0, p = offset; y < height; y += 4, r += 16) {
            int next = p + stride;
            long source0 = (long) LONGS.get(pixels, p);
            long source1 = (long) LONGS.get(pixels, next);
            long even0 = ResidualLanes.addEven(residual[r] + (residual[r + 2] << 16), source0, SHIFT);
            long odd0 = ResidualLanes.addOdd(residual[r + 1] + (residual[r + 3] << 16), source0, SHIFT);
            long even1 = ResidualLanes.addEven(residual[r + 4] + (residual[r + 6] << 16), source1, SHIFT);
            long odd1 = ResidualLanes.addOdd(residual[r + 5] + (residual[r + 7] << 16), source1, SHIFT);
            if (!ResidualLanes.isOutside(even0 | odd0 | even1 | odd1, SHIFT)) {
                LONGS.set(pixels, p, ResidualLanes.pack(even0, odd0, SHIFT));
                LONGS.set(pixels, next, ResidualLanes.pack(even1, odd1, SHIFT));
            } else {
                clampedRows |= 3L << y;
            }
            p = next + stride;
            next = p + stride;
            source0 = (long) LONGS.get(pixels, p);
            source1 = (long) LONGS.get(pixels, next);
            even0 = ResidualLanes.addEven(residual[r + 8] + (residual[r + 10] << 16), source0, SHIFT);
            odd0 = ResidualLanes.addOdd(residual[r + 9] + (residual[r + 11] << 16), source0, SHIFT);
            even1 = ResidualLanes.addEven(residual[r + 12] + (residual[r + 14] << 16), source1, SHIFT);
            odd1 = ResidualLanes.addOdd(residual[r + 13] + (residual[r + 15] << 16), source1, SHIFT);
            if (!ResidualLanes.isOutside(even0 | odd0 | even1 | odd1, SHIFT)) {
                LONGS.set(pixels, p, ResidualLanes.pack(even0, odd0, SHIFT));
                LONGS.set(pixels, next, ResidualLanes.pack(even1, odd1, SHIFT));
            } else {
                clampedRows |= 12L << y;
            }
            p = next + stride;
        }
        if (clampedRows != 0L) addClampedColumns(residual, 4, pixels, offset, stride, clampedRows);
    }

    @Override
    void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height) {
        offset += column;
        long evenResidual = residual[0] + (residual[2] << 16);
        long oddResidual = residual[1] + (residual[3] << 16);
        long clampedRows = 0L;
        for (int y = 0, p = offset; y < height; y++, p += stride) {
            long source = (long) LONGS.get(pixels, p);
            long even = ResidualLanes.addEven(evenResidual, source, SHIFT);
            long odd = ResidualLanes.addOdd(oddResidual, source, SHIFT);
            if (ResidualLanes.isOutside(even | odd, SHIFT)) {
                clampedRows |= 1L << y;
            } else {
                LONGS.set(pixels, p, ResidualLanes.pack(even, odd, SHIFT));
            }
        }
        if (clampedRows != 0L) addClampedColumns(residual, 0, pixels, offset, stride, clampedRows);
    }

    @Override
    void addColumns4(long[] residual, int step, byte[] pixels, int offset, int stride, int height) {
        long clampedRows = 0L;
        for (int y = 0, r = 0, p = offset; y < height; y++, r += step, p += stride) {
            long sum = ResidualLanes.addEven(residual[r] + (residual[r + 1] << 16), IntraLanes.spread((int) INTS.get(pixels, p)), SHIFT);
            if (ResidualLanes.isOutside(sum, SHIFT)) {
                clampedRows |= 1L << y;
            } else {
                INTS.set(pixels, p, IntraLanes.pack((sum >>> SHIFT) & IntraLanes.EVEN));
            }
        }
        for (; clampedRows != 0L; clampedRows &= clampedRows - 1L) {
            int y = Long.numberOfTrailingZeros(clampedRows);
            int r = y * step;
            int p = offset + (y * stride);
            INTS.set(pixels, p, IntraLanes.pack(ResidualLanes.addClamped(residual[r] + (residual[r + 1] << 16), IntraLanes.spread((int) INTS.get(pixels, p)), SHIFT)));
        }
    }

    private static void addClampedColumns(long[] residual, int step, byte[] pixels, int offset, int stride, long rows) {
        for (; rows != 0L; rows &= rows - 1L) {
            int y = Long.numberOfTrailingZeros(rows);
            int r = y * step;
            int p = offset + (y * stride);
            LONGS.set(pixels, p, ResidualLanes.addClamped(residual[r] + (residual[r + 2] << 16), residual[r + 1] + (residual[r + 3] << 16), (long) LONGS.get(pixels, p), SHIFT));
        }
    }

}
