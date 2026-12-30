package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vpx.ScaledPredictor;
import de.keksuccino.persephone.media.video.vpx.SubpelPredictor;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteInterKernels implements InterKernels {

    private final SubpelPredictor subpel = new SubpelPredictor();
    private final ScaledPredictor scaled = new ScaledPredictor();

    @Override
    public void subpel(byte[] source, int position, int stride, int filter, int fractionX, int fractionY, int width, int height, byte[] target, int offset, int targetStride, boolean average) {
        this.subpel.predict(source, position, stride, filter, fractionX, fractionY, width, height, target, offset, targetStride, average);
    }

    @Override
    public void scaled(byte[] source, int position, int stride, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, boolean average) {
        this.scaled.predict(source, position, stride, filter, fractionX, stepX, fractionY, stepY, width, height);
        // Whole-pixel prediction does the rest
        this.subpel.predict(this.scaled.pixels, 0, ScaledPredictor.STRIDE, filter, 0, 0, width, height, target, offset, targetStride, average);
    }

}
