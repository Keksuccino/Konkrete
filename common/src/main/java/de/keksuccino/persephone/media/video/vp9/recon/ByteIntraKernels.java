package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;
import de.keksuccino.persephone.media.video.vpx.TrueMotionPredictor;
import java.util.Arrays;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteIntraKernels implements IntraKernels {

    // What replaces pixels that don't exist
    private static final byte MISSING_ABOVE = 127;
    private static final byte MISSING_LEFT = (byte) 129;

    private final DirectionalIntraPredictor directional = new ByteDirectionalIntraPredictor();

    @Override
    public void completeAbove(byte[] above, int aboveOffset, boolean haveAbove, boolean haveLeft, int size, int available, byte[] scratch) {
        int end = EDGE_START + Math.max(size, 8);
        if (haveAbove) {
            scratch[EDGE_START - 1] = haveLeft ? above[aboveOffset - 1] : MISSING_LEFT;
            System.arraycopy(above, aboveOffset, scratch, EDGE_START, available);
            Arrays.fill(scratch, EDGE_START + available, end, above[aboveOffset + available - 1]);
        } else {
            Arrays.fill(scratch, EDGE_START - 1, end, MISSING_ABOVE);
        }
    }

    @Override
    public void completeLeft(byte[] left, int leftOffset, int leftStep, boolean haveLeft, int size, int available, byte[] scratch) {
        if (haveLeft) {
            for (int y = 0; y < size; y++) scratch[y] = left[leftOffset + (Math.min(y, available - 1) * leftStep)];
        } else {
            Arrays.fill(scratch, 0, size, MISSING_LEFT);
        }
    }

    @Override
    public void dc(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        BasicIntraPredictor.fill(target, offset, stride, size, size, BasicIntraPredictor.dc(size, size, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft));
    }

    @Override
    public void vertical(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset) {
        BasicIntraPredictor.vertical(target, offset, stride, size, size, above, aboveOffset);
    }

    @Override
    public void horizontal(byte[] target, int offset, int stride, int size, byte[] left, int leftOffset, int leftStep) {
        BasicIntraPredictor.horizontal(target, offset, stride, size, size, left, leftOffset, leftStep);
    }

    @Override
    public void trueMotion(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        TrueMotionPredictor.predict(target, offset, stride, size, size, above, aboveOffset, left, leftOffset, leftStep, above[aboveOffset - 1] & 255);
    }

    @Override
    public void directional(byte[] target, int offset, int stride, int size, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        this.directional.predict(target, offset, stride, size, mode, above, aboveOffset, left, leftOffset, leftStep);
    }

}
