package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteRestorationKernels implements RestorationKernels {

    private final WienerFilter wiener = new WienerFilter(8);
    private final SelfGuidedFilter selfGuided = new SelfGuidedFilter();

    @Override
    public void wiener(@NotNull RestorationRows rows, long unit) {
        this.wiener.filter(rows, unit);
    }

    @Override
    public void selfGuided(@NotNull RestorationRows rows, int set, int xqd0, int xqd1) {
        this.selfGuided.filter(rows, set, xqd0, xqd1);
    }

}
