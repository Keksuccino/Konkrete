package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.InverseWalshHadamard;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortConstantAdder;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortResidualLanes;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import org.jetbrains.annotations.Nullable;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel. They add four pixels at once, {@link ShortResidualLanes} explains the math.<br><br>
 *
 * With 12 bits, the values in the transforms can need more than the 18 bits that the fast code has space for. But none of them can get larger than the sum of all absolute coefficients, except for rounding errors.
 * So that sum tells which blocks have to go to {@link WideInverseTransform}. In normal videos, nearly no block needs it.
 */
final class ShortResidualKernels extends InverseTransform {

    /** Two longs with the columns n and n + 2 make four pixels in their normal order. */
    private static final int PAIR_DISTANCE = 2;
    /** The highest sum of the absolute coefficients for the fast code. That's a bit less than the largest value with 18 bits, because of the rounding errors. */
    private static final int LIMIT = 130000;

    private final int bitDepth;
    /** The highest value of a pixel. */
    private final int maximum;
    /** NULL with 10 bits, because valid videos don't need it there. */
    @Nullable
    private final WideInverseTransform wide;
    private final int[] lossless = new int[16];

    /**
     * @param bitDepth 10 or 12.
     */
    ShortResidualKernels(int bitDepth) {
        super(PAIR_DISTANCE);
        this.bitDepth = bitDepth;
        this.maximum = (1 << bitDepth) - 1;
        this.wide = (bitDepth > 10) ? new WideInverseTransform(this.maximum) : null;
    }

    @Override
    public void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride) {
        if ((this.wide != null) && !lossless && !isBelowLimit(commands, position, count)) {
            this.wide.add(commands, position, count, txSize, txType, pixels, offset, stride);
        } else {
            super.add(commands, position, count, txSize, txType, lossless, pixels, offset, stride);
        }
    }

    private static boolean isBelowLimit(int[] commands, int position, int count) {
        // The sum of 1024 coefficients with 22 bits just doesn't fit into an int
        long sum = 0L;
        for (int n = position; n < (position + count); n++) sum += Math.abs(BlockCommands.coefficient(commands[n]));
        return sum <= LIMIT;
    }

    @Override
    int value(int command) {
        return BlockCommands.coefficient(command);
    }

    @Override
    void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        InverseWalshHadamard.addShorts(this.lossless, commands, position, count, pixels, offset, stride, this.bitDepth);
    }

    @Override
    void addToBlock(int value, byte[] pixels, int offset, int stride, int size) {
        ShortConstantAdder.addToBlock(value, pixels, offset, stride, size, size, this.maximum);
    }

    @Override
    void addToRow(int value, byte[] pixels, int offset, int width) {
        ShortConstantAdder.addToRow(value, pixels, offset, width, this.maximum);
    }

    @Override
    void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift) {
        long bias = ShortResidualLanes.bias(shift);
        long maximum = this.maximum * ShortLanes.LANES;
        for (int y = 0, r = 0, p = offset + (column << 1); y < height; y++, r += 4, p += stride) {
            ShortLanes.setRow(pixels, p, ShortResidualLanes.add(ShortResidualLanes.pack(residual[r], residual[r + 1], bias, shift), ShortLanes.getRow(pixels, p), maximum));
            ShortLanes.setRow(pixels, p + 8, ShortResidualLanes.add(ShortResidualLanes.pack(residual[r + 2], residual[r + 3], bias, shift), ShortLanes.getRow(pixels, p + 8), maximum));
        }
    }

    @Override
    void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift) {
        long bias = ShortResidualLanes.bias(shift);
        long maximum = this.maximum * ShortLanes.LANES;
        long left = ShortResidualLanes.pack(residual[0], residual[1], bias, shift);
        long right = ShortResidualLanes.pack(residual[2], residual[3], bias, shift);
        for (int y = 0, p = offset + (column << 1); y < height; y++, p += stride) {
            ShortLanes.setRow(pixels, p, ShortResidualLanes.add(left, ShortLanes.getRow(pixels, p), maximum));
            ShortLanes.setRow(pixels, p + 8, ShortResidualLanes.add(right, ShortLanes.getRow(pixels, p + 8), maximum));
        }
    }

    @Override
    void addBlock4x4(long[] residual, byte[] pixels, int offset, int stride) {
        long bias = ShortResidualLanes.bias(4);
        long maximum = this.maximum * ShortLanes.LANES;
        for (int r = 0, p = offset; r < 16; r += 4, p += stride) {
            ShortLanes.setRow(pixels, p, ShortResidualLanes.add(ShortResidualLanes.pack(residual[r], residual[r + 1], bias, 4), ShortLanes.getRow(pixels, p), maximum));
        }
    }

}
