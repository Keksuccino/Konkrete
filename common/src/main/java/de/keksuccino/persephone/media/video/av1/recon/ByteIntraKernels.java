package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteIntraKernels implements IntraKernels {

    private final DirectionalIntraPredictor directional = new ByteDirectionalIntraPredictor();
    private final ChromaFromLumaPredictor chromaFromLuma = new ChromaFromLumaPredictor();

    @Override
    public void completeEdges(byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, int width, int height, boolean haveAbove, boolean haveLeft, int availableWidth, int availableHeight, byte[] aboveScratch, byte[] leftScratch) {
        int corner = 128;
        if (haveAbove) {
            corner = above[haveLeft ? (aboveOffset - 1) : aboveOffset];
            for (int x = 0; x < width; x++) {
                aboveScratch[EDGE_START + x] = above[aboveOffset + Math.min(x, availableWidth - 1)];
            }
        }
        if (haveLeft) {
            if (!haveAbove) corner = left[leftOffset];
            for (int y = 0; y < height; y++) {
                leftScratch[EDGE_START + y] = left[leftOffset + (Math.min(y, availableHeight - 1) * leftStep)];
            }
        }
        if (!haveAbove) BasicIntraPredictor.fill(aboveScratch, EDGE_START, 0, width, 1, haveLeft ? (corner & 255) : 127);
        if (!haveLeft) BasicIntraPredictor.fill(leftScratch, EDGE_START, 0, height, 1, haveAbove ? (corner & 255) : 129);
        aboveScratch[EDGE_START - 1] = (byte) corner;
    }

    @Override
    public void dc(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        BasicIntraPredictor.fill(target, offset, stride, width, height, BasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft));
    }

    @Override
    public void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset) {
        BasicIntraPredictor.vertical(target, offset, stride, width, height, above, aboveOffset);
    }

    @Override
    public void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep) {
        BasicIntraPredictor.horizontal(target, offset, stride, width, height, left, leftOffset, leftStep);
    }

    @Override
    public void smooth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        SmoothIntraPredictor.smooth(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void smoothVertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        SmoothIntraPredictor.smoothVertical(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void smoothHorizontal(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        SmoothIntraPredictor.smoothHorizontal(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void paeth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        PaethIntraPredictor.predict(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void recursive(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        RecursiveIntraPredictor.predict(target, offset, stride, width, height, mode, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void directional(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth) {
        this.directional.predict(target, offset, stride, width, height, angle, above, aboveOffset, aboveCount, leftCount, haveAbove, haveLeft, filterEdges, smooth);
    }

    @Override
    public void loadLuma(byte[] luma, int offset, int stride, int shiftX, int shiftY, int width, int height, int availableWidth, int availableHeight) {
        this.chromaFromLuma.load(luma, offset, stride, shiftX, shiftY, width, height, availableWidth, availableHeight);
    }

    @Override
    public void chromaFromLuma(byte[] target, int offset, int stride, int width, int height, int alpha, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        int dc = BasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft);
        this.chromaFromLuma.predict(target, offset, stride, width, height, alpha, dc);
    }

    @Override
    public void palette(byte[] target, int offset, int stride, int width, int height, int[] commands, int colors, int map, int mapStride, boolean secondHalf) {
        PaletteIntraPredictor.predict(target, offset, stride, width, height, commands, colors, map, mapStride, secondHalf);
    }

}
