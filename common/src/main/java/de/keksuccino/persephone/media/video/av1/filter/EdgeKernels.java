package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;

/**
 * Filters the pixels on both sides of an edge (sections 7.14.4 to 7.14.6 of the specification). There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch
 * memory.<br><br>
 *
 * An edge consists of pieces with 8 pixels each. Positions and strides count bytes. Both halves of a piece can have different limits. They are the ones for the
 * {@link de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits#getIndex index} of a sharpness and a level, and with level 0 the pixels don't change. At least one of the two levels is never 0. With more than 8 bits per pixel, the limits get
 * multiplied by 4 or 16, like the pixels.<br><br>
 *
 * The type tells how many pixels on both sides of the edge get read and changed. It's never more than 7. <b>At horizontal edges, only the rows that the type can change may get written</b>, not even with their old
 * values, because other threads may already filter the rows behind them. At vertical edges, it's fine to write 4 or 8 pixels on both sides, as long as the type reads more than half of them.
 */
interface EdgeKernels {

    /**
     * Filters neighbor pieces of a vertical edge, from the top to the bottom.
     *
     * @param position Index of the first pixel on the right side of the edge.
     * @param count Number of pieces, 1 to 4. All of them have the same type and limits.
     * @param firstLimits For the upper 4 rows of every piece.
     * @param secondLimits For the lower 4 rows of every piece.
     */
    void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits);

    /**
     * Filters neighbor pieces of a horizontal edge, from the left to the right.
     *
     * @param position Index of the first pixel below the edge.
     * @param count Number of pieces, 1 to 4. All of them have the same type and limits.
     * @param firstLimits For the left 4 columns of every piece.
     * @param secondLimits For the right 4 columns of every piece.
     */
    void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int firstLimits, int secondLimits);

}
