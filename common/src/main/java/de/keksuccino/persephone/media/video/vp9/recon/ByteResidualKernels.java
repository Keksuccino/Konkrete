package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ConstantAdder;
import de.keksuccino.persephone.media.video.decoder.pixel.InverseWalshHadamard;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteResidualKernels extends InverseTransform {

    /** Splitting 8 pixels into even and odd ones needs no shuffling if a long has the columns n and n + 4. */
    private static final int PAIR_DISTANCE = 4;

    private final int[] lossless = new int[16];

    ByteResidualKernels() {
        super(PAIR_DISTANCE);
    }

    @Override
    int value(int command) {
        return (short) command;
    }

    @Override
    void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        InverseWalshHadamard.add(this.lossless, commands, position, count, pixels, offset, stride);
    }

    @Override
    void addToBlock(int value, byte[] pixels, int offset, int stride, int size) {
        ConstantAdder.addToBlock(value, pixels, offset, stride, size, size);
    }

    @Override
    void addToRow(int value, byte[] pixels, int offset, int width) {
        ConstantAdder.addToRow(value, pixels, offset, width);
    }

    @Override
    void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift) {
        ResidualAdder.add(residual, pixels, offset + column, stride, height, shift);
    }

    @Override
    void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift) {
        ResidualAdder.addEqualRows(residual, pixels, offset + column, stride, height, shift);
    }

    @Override
    void addBlock4x4(long[] residual, byte[] pixels, int offset, int stride) {
        ResidualAdder.addBlock4x4(residual, pixels, offset, stride);
    }

}
