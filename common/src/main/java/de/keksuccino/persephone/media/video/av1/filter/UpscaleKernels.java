package de.keksuccino.persephone.media.video.av1.filter;

/**
 * Stretches rows of pixels. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.
 */
interface UpscaleKernels {

    /**
     * Stretches neighbor rows of a plane into another array, or in place if the source and the target are the same (section 7.16 of the specification). Offsets and strides count bytes, and widths count pixels.
     * It may write up to 8 bytes behind every row.
     *
     * @param rows Number of rows.
     * @param width How many pixels of every row exist. Pixels outside of a row get the value of the first or the last one.
     * @param targetWidth How many pixels to write per row.
     * @param position Position of the first pixel in the source, in units of 1/16384 pixels, plus one whole pixel. So the 8 taps of its filter belong to the pixels from {@code (position >> 14) - 4} on.
     * @param step How much the position grows with every pixel.
     */
    void upscale(byte[] source, int offset, int stride, byte[] target, int targetOffset, int targetStride, int rows, int width, int targetWidth, int position, int step);

}
