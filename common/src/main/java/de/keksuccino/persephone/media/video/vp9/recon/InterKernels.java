package de.keksuccino.persephone.media.video.vp9.recon;

/**
 * The calculations with pixels that {@link InterReconstructor} needs. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.<br><br>
 *
 * Positions, offsets and strides count bytes, and sizes count pixels. Blocks have a width of 4 pixels or a multiple of 8, and 4 to 64 rows.<br><br>
 *
 * The fractions are positions between two pixels in units of 1/16 pixels. The filters need 3 more pixels before and 4 more after the block, in every direction with a fraction or a step. All of these
 * pixels have to be there. The array also has to have at least 8 more bytes before and after them, which can contain anything.
 */
interface InterKernels {

    /**
     * Predicts a block from a reference frame with the same size as the current frame.
     *
     * @param position Index of the first pixel in {@code source}, without the fractions.
     * @param filter See {@link de.keksuccino.persephone.media.video.vpx.SubpelFilters}.
     * @param average If the target gets the average of its old pixels and the prediction, rounded up. That's how blocks combine two reference frames.
     */
    void subpel(byte[] source, int position, int stride, int filter, int fractionX, int fractionY, int width, int height, byte[] target, int offset, int targetStride, boolean average);

    /**
     * Predicts a block from a reference frame with another size than the current frame. The parameters are the ones of {@link #subpel}, except for the steps.
     *
     * @param stepX Distance between two columns in the reference frame, in units of 1/16 pixels.
     * @param stepY The same for two rows.
     */
    void scaled(byte[] source, int position, int stride, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, boolean average);

}
