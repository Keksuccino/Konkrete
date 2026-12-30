package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

/**
 * The kernels for video with 10 and 12 bits, with two bytes per pixel.
 */
final class ShortRestorationKernels implements RestorationKernels {

    private final WienerFilter wiener;
    private final ShortSelfGuidedFilter selfGuided;

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortRestorationKernels(int bitDepth) {
        this.wiener = new WienerFilter(bitDepth);
        this.selfGuided = new ShortSelfGuidedFilter(bitDepth);
    }

    @Override
    public void wiener(@NotNull RestorationRows rows, long unit) {
        this.wiener.filter(rows, unit);
    }

    @Override
    public void selfGuided(@NotNull RestorationRows rows, int set, int xqd0, int xqd1) {
        this.selfGuided.filter(rows, set, xqd0, xqd1);
    }

}
