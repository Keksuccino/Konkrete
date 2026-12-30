package de.keksuccino.persephone.media.video.vp9.filter;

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

    @Override
    public void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int limits) {
        this.columns.filter(pixels, position, stride, count, type, DeblockLimits.get(limits));
    }

    @Override
    public void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int limits) {
        this.rows.filter(pixels, position, stride, count, type, DeblockLimits.get(limits));
    }

}
