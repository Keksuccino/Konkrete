package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortBasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel.
 */
final class ShortIntraKernels implements IntraKernels {

    private final int bitDepth;
    /** The highest value of a pixel in every lane. */
    private final long maximum;
    // What replaces pixels that don't exist
    private final int missingAbove;
    private final int missingLeft;
    private final DirectionalIntraPredictor directional = new ShortDirectionalIntraPredictor();

    /**
     * @param bitDepth 10 or 12.
     */
    ShortIntraKernels(int bitDepth) {
        this.bitDepth = bitDepth;
        this.maximum = ((1 << bitDepth) - 1) * ShortLanes.LANES;
        this.missingAbove = (1 << (bitDepth - 1)) - 1;
        this.missingLeft = (1 << (bitDepth - 1)) + 1;
    }

    @Override
    public void completeAbove(byte[] above, int aboveOffset, boolean haveAbove, boolean haveLeft, int size, int available, byte[] scratch) {
        int length = Math.max(size, 8);
        int corner = this.missingAbove;
        int last = this.missingAbove;
        if (haveAbove) {
            corner = haveLeft ? ShortLanes.getPixel(above, aboveOffset - 2) : this.missingLeft;
            last = ShortLanes.getPixel(above, aboveOffset + ((available - 1) << 1));
            System.arraycopy(above, aboveOffset, scratch, EDGE_START, available << 1);
        } else {
            available = 0;
        }
        ShortLanes.setPixel(scratch, EDGE_START - 2, corner);
        for (int x = available; x < length; x++) ShortLanes.setPixel(scratch, EDGE_START + (x << 1), last);
    }

    @Override
    public void completeLeft(byte[] left, int leftOffset, int leftStep, boolean haveLeft, int size, int available, byte[] scratch) {
        for (int y = 0; y < size; y++) {
            ShortLanes.setPixel(scratch, y << 1, haveLeft ? ShortLanes.getPixel(left, leftOffset + (Math.min(y, available - 1) * leftStep)) : this.missingLeft);
        }
    }

    @Override
    public void dc(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        ShortBasicIntraPredictor.fill(target, offset, stride, size, size, ShortBasicIntraPredictor.dc(size, size, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft, this.bitDepth));
    }

    @Override
    public void vertical(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset) {
        ShortBasicIntraPredictor.vertical(target, offset, stride, size, size, above, aboveOffset);
    }

    @Override
    public void horizontal(byte[] target, int offset, int stride, int size, byte[] left, int leftOffset, int leftStep) {
        ShortBasicIntraPredictor.horizontal(target, offset, stride, size, size, left, leftOffset, leftStep);
    }

    @Override
    public void trueMotion(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = ShortLanes.getPixel(above, aboveOffset - 2);
        for (int y = 0; y < size; y++, offset += stride, leftOffset += leftStep) {
            // All pixels of a row get the same difference
            long add = ((ShortLanes.getPixel(left, leftOffset) - corner) * ShortLanes.LANES) + ShortLanes.TOP_BITS;
            for (int x = 0; x < (size << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, ShortLanes.clampRarely(ShortLanes.getRow(above, aboveOffset + x) + add, this.maximum));
            }
        }
    }

    @Override
    public void directional(byte[] target, int offset, int stride, int size, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        this.directional.predict(target, offset, stride, size, mode, above, aboveOffset, left, leftOffset, leftStep);
    }

}
