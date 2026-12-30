package de.keksuccino.persephone.media.video.vp9.filter;

import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;

/**
 * Filters the pixels on both sides of an edge (section 8.8.5 of the specification). There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch
 * memory.<br><br>
 *
 * An edge consists of pieces with 8 pixels each. Positions and strides count bytes. The limits are the ones for the
 * {@link de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits#getIndex index} of a sharpness and a level. With more than 8 bits per pixel, they get multiplied by 4 or 16, like the pixels.
 */
interface EdgeKernels {

    /**
     * Filters neighbor pieces of a vertical edge, from the top to the bottom.
     *
     * @param position Index of the first pixel on the right side of the edge.
     * @param count Number of pieces.
     */
    void filterVertical(byte[] pixels, int position, int stride, int count, DeblockType type, int limits);

    /**
     * Filters neighbor pieces of a horizontal edge, from the left to the right.
     *
     * @param position Index of the first pixel below the edge.
     * @param count Number of pieces.
     */
    void filterHorizontal(byte[] pixels, int position, int stride, int count, DeblockType type, int limits);

}
