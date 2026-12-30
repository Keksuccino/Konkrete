package de.keksuccino.persephone.media.video.av1.recon;

/**
 * The kernels for 8-bit video, with one byte per pixel. {@link PixelLanes} describes the format of the predictions.
 */
final class ByteInterKernels implements InterKernels {

    private final SubpelPredictor subpel = new SubpelPredictor();
    private final ScaledPredictor scaled = new ScaledPredictor();
    private final WarpPredictor warped = new WarpPredictor();

    @Override
    public long[] createPredictions() {
        return new long[(128 * 128) / 4];
    }

    @Override
    public void subpel(byte[] source, int position, int stride, int filterX, int fractionX, int filterY, int fractionY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        this.subpel.predict(source, position, stride, filterX, fractionX, filterY, fractionY, width, height, target, offset, targetStride, predictions);
    }

    @Override
    public void scaled(byte[] source, int position, int stride, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions) {
        this.scaled.predict(source, position, stride, filterX, fractionX, stepX, filterY, fractionY, stepY, width, height, target, offset, targetStride, predictions);
    }

    @Override
    public void warped(WarpModel model, byte[] source, int position, int stride, int fractionX, int fractionY, int height, byte[] target, int offset, int targetStride, long[] predictions, int column, int row, int blockWidth, int blockHeight) {
        this.warped.predict(model, source, position, stride, fractionX, fractionY, height, target, offset, targetStride, predictions, ((column >> 2) * blockHeight) + (2 * row));
    }

    @Override
    public void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height) {
        CompoundBlender.average(first, second, target, offset, stride, width, height);
    }

    @Override
    public void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height) {
        CompoundBlender.averagePixels(first, firstPosition, firstStride, second, secondPosition, secondStride, target, offset, stride, width, height);
    }

    @Override
    public void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height) {
        CompoundBlender.weighted(first, second, weight, target, offset, stride, width, height);
    }

    @Override
    public void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height) {
        CompoundBlender.masked(first, second, mask, maskStride, target, offset, stride, width, height);
    }

    @Override
    public void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height) {
        CompoundBlender.createDifferenceMask(first, second, inverse, mask, maskStride, width, height);
    }

    @Override
    public void blend(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] mask, int maskStride, int width, int height) {
        PixelBlender.blend(target, offset, stride, second, secondStride, mask, maskStride, width, height);
    }

    @Override
    public void blendRows(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] weights, int width, int height) {
        PixelBlender.blendRows(target, offset, stride, second, secondStride, weights, width, height);
    }

}
