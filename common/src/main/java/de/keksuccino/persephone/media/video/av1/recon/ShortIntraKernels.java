package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortBasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel.
 */
final class ShortIntraKernels implements IntraKernels {

    private final int bitDepth;
    private final ShortRecursiveIntraPredictor recursive;
    private final ShortDirectionalIntraPredictor directional;
    private final ShortChromaFromLumaPredictor chromaFromLuma;

    /**
     * @param bitDepth 10 or 12.
     */
    ShortIntraKernels(int bitDepth) {
        this.bitDepth = bitDepth;
        this.recursive = new ShortRecursiveIntraPredictor(bitDepth);
        this.directional = new ShortDirectionalIntraPredictor(bitDepth);
        this.chromaFromLuma = new ShortChromaFromLumaPredictor(bitDepth);
    }

    @Override
    public void completeEdges(byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, int width, int height, boolean haveAbove, boolean haveLeft, int availableWidth, int availableHeight, byte[] aboveScratch, byte[] leftScratch) {
        int middle = 1 << (this.bitDepth - 1);
        int corner = middle;
        if (haveAbove) {
            corner = ShortLanes.getPixel(above, haveLeft ? (aboveOffset - 2) : aboveOffset);
            for (int x = 0; x < width; x++) {
                ShortLanes.setPixel(aboveScratch, EDGE_START + (x << 1), ShortLanes.getPixel(above, aboveOffset + (Math.min(x, availableWidth - 1) << 1)));
            }
        }
        if (haveLeft) {
            if (!haveAbove) corner = ShortLanes.getPixel(left, leftOffset);
            for (int y = 0; y < height; y++) {
                ShortLanes.setPixel(leftScratch, EDGE_START + (y << 1), ShortLanes.getPixel(left, leftOffset + (Math.min(y, availableHeight - 1) * leftStep)));
            }
        }
        if (!haveAbove) ShortBasicIntraPredictor.fill(aboveScratch, EDGE_START, 0, width, 1, haveLeft ? corner : (middle - 1));
        if (!haveLeft) ShortBasicIntraPredictor.fill(leftScratch, EDGE_START, 0, height, 1, haveAbove ? corner : (middle + 1));
        ShortLanes.setPixel(aboveScratch, EDGE_START - 2, corner);
    }

    @Override
    public void dc(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        ShortBasicIntraPredictor.fill(target, offset, stride, width, height, ShortBasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft, this.bitDepth));
    }

    @Override
    public void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset) {
        ShortBasicIntraPredictor.vertical(target, offset, stride, width, height, above, aboveOffset);
    }

    @Override
    public void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep) {
        ShortBasicIntraPredictor.horizontal(target, offset, stride, width, height, left, leftOffset, leftStep);
    }

    @Override
    public void smooth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        ShortSmoothIntraPredictor.smooth(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void smoothVertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        ShortSmoothIntraPredictor.smoothVertical(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void smoothHorizontal(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        ShortSmoothIntraPredictor.smoothHorizontal(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void paeth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        ShortPaethIntraPredictor.predict(target, offset, stride, width, height, above, aboveOffset, left, leftOffset, leftStep);
    }

    @Override
    public void recursive(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        this.recursive.predict(target, offset, stride, width, height, mode, above, aboveOffset, left, leftOffset, leftStep);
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
        int dc = ShortBasicIntraPredictor.dc(width, height, above, aboveOffset, left, leftOffset, leftStep, haveAbove, haveLeft, this.bitDepth);
        this.chromaFromLuma.predict(target, offset, stride, width, height, alpha, dc);
    }

    @Override
    public void palette(byte[] target, int offset, int stride, int width, int height, int[] commands, int colors, int map, int mapStride, boolean secondHalf) {
        ShortPaletteIntraPredictor.predict(target, offset, stride, width, height, commands, colors, map, mapStride, secondHalf);
    }

}
