package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The filters of {@link DeblockRows} and {@link DeblockColumns}.<br><br>
 *
 * The narrow filter changes 2 pixels on each side of the edge. The types with a wider filter only use it for "flat" pixels, whose neighbors on the same side of the edge are nearly the same, and the
 * narrow one for all others.
 */
public enum DeblockType {

    /** AV1 with a filter size of 4, and the simple filter of VP8. Always the narrow filter, which changes 2 pixels on each side, and also only looks at these. */
    AV1_4(0),
    /** VP9 with a filter size of 4, and VP8 for the edges inside of macroblocks. The narrow filter too, but 4 pixels on each side have to be within the limits. */
    NARROW(0),
    /** VP8 for the edges between macroblocks. Changes 3 pixels on each side. */
    VP8_MACROBLOCK(0),
    /** AV1 chroma. Its wider filter also changes 2 pixels on each side. */
    AV1_6(6),
    /** AV1 luma and VP9 with a filter size of 8. Its wider filter changes 3 pixels on each side. */
    WIDE_8(8),
    /** AV1 luma with a filter size of 16. Its wider filters change up to 6 pixels on each side. */
    AV1_14(14),
    /** VP9 with a filter size of 16. Its wider filters change up to 7 pixels on each side. */
    VP9_16(16);

    /** Number of pixels that the widest filter looks at, or 0 if flat pixels don't get another filter. */
    final int size;

    DeblockType(int size) {
        this.size = size;
    }

}
