package de.keksuccino.persephone.media.video.av1.filter;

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

    @Override
    public void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits) {
        this.filter.filterColumns(pixels, position, stride, count, type, firstLimits, secondLimits);
    }

    @Override
    public void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits) {
        this.filter.filterRows(pixels, position, stride, count, type, firstLimits, secondLimits);
    }

}
