package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.decoder.pixel.DeblockColumns;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockRows;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;

/**
 * The kernels for 8-bit video, with one byte per pixel.
 */
final class ByteEdgeKernels implements EdgeKernels {

    private final DeblockColumns columns = new DeblockColumns();
    private final DeblockRows rows = new DeblockRows();
    /** For pieces whose halves have different limits. */
    private final DeblockLimits combinedLimits = new DeblockLimits();

    @Override
    public void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits) {
        this.columns.filter(pixels, position, stride, count, type, this.getLimits(firstLimits, secondLimits));
    }

    @Override
    public void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits) {
        this.rows.filter(pixels, position, stride, count, type, this.getLimits(firstLimits, secondLimits));
    }

    private DeblockLimits getLimits(int first, int second) {
        DeblockLimits limits = DeblockLimits.get(first);
        if (first == second) return limits;
        this.combinedLimits.combine(limits, DeblockLimits.get(second));
        return this.combinedLimits;
    }

}
