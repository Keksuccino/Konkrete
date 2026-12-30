package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vpx.ShortScaledPredictor;
import de.keksuccino.persephone.media.video.vpx.ShortSubpelPredictor;
import org.jetbrains.annotations.Nullable;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel.
 */
final class ShortInterKernels implements InterKernels {

    /** NULL for 12 bits, which use {@link #scaled} for everything. */
    @Nullable
    private final ShortSubpelPredictor subpel;
    private final ShortScaledPredictor scaled;

    /**
     * @param bitDepth 10 or 12.
     */
    ShortInterKernels(int bitDepth) {
        this.subpel = (bitDepth == 10) ? new ShortSubpelPredictor() : null;
        this.scaled = new ShortScaledPredictor(bitDepth);
    }

    @Override
    public void subpel(byte[] source, int position, int stride, int filter, int fractionX, int fractionY, int width, int height, byte[] target, int offset, int targetStride, boolean average) {
        if (this.subpel != null) {
            this.subpel.predict(source, position, stride, filter, fractionX, fractionY, width, height, target, offset, targetStride, average);
        } else {
            this.scaled.predict(source, position, stride, filter, fractionX, ShortScaledPredictor.WHOLE_PIXEL, fractionY, ShortScaledPredictor.WHOLE_PIXEL, width, height, target, offset, targetStride, average);
        }
    }

    @Override
    public void scaled(byte[] source, int position, int stride, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, boolean average) {
        this.scaled.predict(source, position, stride, filter, fractionX, stepX, fractionY, stepY, width, height, target, offset, targetStride, average);
    }

}
