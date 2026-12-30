package de.keksuccino.persephone.media.video.vp9.filter;

import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortDeblockFilter;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel.
 */
final class ShortEdgeKernels implements EdgeKernels {

    private final ShortDeblockFilter filter;

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortEdgeKernels(int bitDepth) {
        this.filter = new ShortDeblockFilter(bitDepth);
    }

    // Only AV1 has pieces whose halves have different limits

    @Override
    public void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int limits) {
        this.filter.filterColumns(pixels, position, stride, count, type, limits, limits);
    }

    @Override
    public void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int limits) {
        this.filter.filterRows(pixels, position, stride, count, type, limits, limits);
    }

}
