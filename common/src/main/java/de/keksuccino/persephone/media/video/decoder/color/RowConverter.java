package de.keksuccino.persephone.media.video.decoder.color;

/**
 * Turns the YUV values of a row into RGB pixels. Several threads can use the same one.
 */
@FunctionalInterface
interface RowConverter {

    /**
     * @param u Values of the U plane times {@link PlaneRows#CHROMA_SCALE}.
     * @param v Values of the V plane times {@link PlaneRows#CHROMA_SCALE}.
     * @param y The row in the picture.
     * @param pixels Gets {@code width} pixels as {@code 0xAARRGGBB}, starting at {@code offset}.
     */
    void convert(int[] luma, int[] u, int[] v, int y, int[] pixels, int offset, int width);

}
