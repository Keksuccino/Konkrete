package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BlockCopier;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel. {@link ShortPixelLanes} describes the format of the predictions.
 */
final class ShortInterKernels implements InterKernels {

    private final int bitDepth;
    private final ShortCompoundBlender blender;
    /** NULL for 12 bits, which use {@link #scaled} for everything. */
    private final ShortSubpelPredictor subpel;
    /** For large blocks with 10 bits. NULL for 12 bits, and on processors where {@link #subpel} is faster for all blocks. */
    private final ShortLargeBlockPredictor largeSubpel;
    private final ShortScaledPredictor scaled;
    private final ShortWarpPredictor warped;
    /** The second prediction of a block that gets averaged right away. Only for 12 bits, NULL otherwise. */
    private final long[] secondPrediction;

    ShortInterKernels(int bitDepth) {
        this.bitDepth = bitDepth;
        this.blender = new ShortCompoundBlender(bitDepth);
        this.subpel = (bitDepth == 10) ? new ShortSubpelPredictor(this.blender) : null;
        this.largeSubpel = ((bitDepth == 10) && ShortLargeBlockPredictor.IS_FASTER) ? new ShortLargeBlockPredictor() : null;
        this.scaled = new ShortScaledPredictor(bitDepth);
        this.warped = new ShortWarpPredictor(bitDepth);
        this.secondPrediction = (bitDepth == 10) ? null : this.createPredictions();
    }

    @Override
    public long[] createPredictions() {
        return new long[ShortPixelLanes.PREDICTION_LONGS];
    }

    @Override
    public void subpel(byte[] source, int position, int stride, int filterX, int fractionX, int filterY, int fractionY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        if (((fractionX | fractionY) == 0) && (predictions == null)) {
            BlockCopier.copy(source, position, stride, target, offset, targetStride, 2 * width, height);
        } else if (this.subpel != null) {
            int x = SubpelFilters.index(filterX, fractionX);
            int y = SubpelFilters.index(filterY, fractionY);
            if (ShortPixelLanes.isLarge(width, height)) {
                this.largeSubpel.predict(source, position, stride, x, y, width, height, target, offset, targetStride, predictions);
            } else {
                this.subpel.predict(source, position, stride, x, y, width, height, target, offset, targetStride, predictions);
            }
        } else if ((target == null) || (predictions == null)) {
            this.scaled.predict(source, position, stride, filterX, fractionX << 6, ShortScaledPredictor.WHOLE_PIXEL, filterY, fractionY << 6, ShortScaledPredictor.WHOLE_PIXEL, width, height, target, offset, targetStride, predictions);
        } else {
            this.scaled.predict(source, position, stride, filterX, fractionX << 6, ShortScaledPredictor.WHOLE_PIXEL, filterY, fractionY << 6, ShortScaledPredictor.WHOLE_PIXEL, width, height, null, 0, 0, this.secondPrediction);
            this.blender.average(predictions, this.secondPrediction, target, offset, targetStride, width, height);
        }
    }

    @Override
    public void scaled(byte[] source, int position, int stride, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        this.scaled.predict(source, position, stride, filterX, fractionX, stepX, filterY, fractionY, stepY, width, height, target, offset, targetStride, predictions);
    }

    @Override
    public void warped(WarpModel model, byte[] source, int position, int stride, int fractionX, int fractionY, int height, byte[] target, int offset, int targetStride, long[] predictions, int column, int row, int blockWidth, int blockHeight) {
        int stripStep = ShortPixelLanes.stripStep(blockWidth, blockHeight);
        int rowStep = ShortPixelLanes.rowStep(blockWidth, blockHeight);
        this.warped.predict(model, source, position, stride, fractionX, fractionY, height, target, offset, targetStride, predictions, ((column >> 2) * stripStep) + (row * rowStep), stripStep, rowStep);
    }

    @Override
    public void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height) {
        this.blender.average(first, second, target, offset, stride, width, height);
    }

    @Override
    public void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height) {
        ShortCompoundBlender.averagePixels(first, firstPosition, firstStride, second, secondPosition, secondStride, target, offset, stride, width, height);
    }

    @Override
    public void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height) {
        this.blender.weighted(first, second, weight, target, offset, stride, width, height);
    }

    @Override
    public void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height) {
        this.blender.masked(first, second, mask, maskStride, target, offset, stride, width, height);
    }

    @Override
    public void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height) {
        ShortCompoundBlender.createDifferenceMask(first, second, inverse, mask, maskStride, width, height);
    }

    @Override
    public void blend(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] mask, int maskStride, int width, int height) {
        ShortPixelBlender.blend(target, offset, stride, second, secondStride, mask, maskStride, width, height, this.bitDepth);
    }

    @Override
    public void blendRows(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] weights, int width, int height) {
        ShortPixelBlender.blendRows(target, offset, stride, second, secondStride, weights, width, height, this.bitDepth);
    }

}
