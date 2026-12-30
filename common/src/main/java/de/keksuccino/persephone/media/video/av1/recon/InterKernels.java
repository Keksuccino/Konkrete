package de.keksuccino.persephone.media.video.av1.recon;

/**
 * The calculations with pixels that {@link InterReconstructor} and {@link BlockPredictor} need. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch
 * memory.<br><br>
 *
 * Positions, offsets and strides count bytes, and sizes count pixels. Blocks have a width of 2 or 4 pixels or a multiple of 8, and any height up to 128. All methods write at least 8 bytes per row, even if the block is
 * narrower than that, except for {@link #blend} and {@link #blendRows}, which only write the pixels of the block.<br><br>
 *
 * <b>Predictions:</b> blocks with two reference frames need more precise values than pixels until both of them get mixed. The arrays with these predictions come from {@link #createPredictions()}. Only the
 * implementation knows how they are stored, and that can depend on the size of the block. So predictions always have to go back into the same object, together with the same width and height.<br><br>
 *
 * <b>Reference frames:</b> {@link BlockPredictor} finds the pixels and makes sure that all of them are there, so the kernels never have to care about the edges of a frame. The fractions are positions between two
 * pixels. The filters need 3 more pixels before and 4 more after the block, in every direction with a fraction or a step. The array also has at least 8 more bytes before and after all of these pixels, which can
 * contain anything.
 */
interface InterKernels {

    /**
     * Creates an array for one prediction of a block. It's large enough for every block and can be used again and again.
     */
    long[] createPredictions();

    /**
     * Predicts a block from a reference frame with the same size as the current frame, either as finished pixels (only {@code target}), as predictions (only {@code predictions}), or as the average of itself and
     * the predictions that are already in the array (both).
     *
     * @param position Index of the first pixel in {@code source}, without the fractions.
     * @param filterX Horizontal filter, see {@link SubpelFilters#select(int, int)}.
     * @param fractionX In units of 1/16 pixels.
     * @param target Where the pixels go, NULL for predictions.
     * @param predictions NULL for finished pixels.
     */
    void subpel(byte[] source, int position, int stride, int filterX, int fractionX, int filterY, int fractionY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions);

    /**
     * Predicts a block from a reference frame with another size than the current frame. The parameters are the ones of {@link #subpel}, except for the fractions and steps. It can't average, so either
     * {@code target} or {@code predictions} has to be NULL.
     *
     * @param fractionX In units of 1/1024 pixels.
     * @param stepX Distance between two columns in the reference frame, in units of 1/1024 pixels.
     * @param stepY The same for two rows.
     */
    void scaled(byte[] source, int position, int stride, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, long[] predictions);

    /**
     * Predicts one area of a block with a motion model, so every pixel has its own filter (section 7.11.3.5 of the specification). An area has a width of 8 pixels and up to 8 rows. Each one has its own place in the
     * reference frame. It can't average, so either {@code target} or {@code predictions} has to be NULL.
     *
     * @param position Index of the first pixel that the filters read in {@code source}. They need 15 pixels per row, and 7 more rows than {@code height}.
     * @param fractionX Position between two pixels for the first pixel of the first row that the horizontal filter reads, in units of 1/65536 pixels. It can be negative or larger than a pixel, because the filters
     *                  keep reading the same pixels when the model moves the position away from them.
     * @param fractionY The same for the first pixel of the area and the vertical filter.
     * @param height Rows of the area. Only the last areas of a block can have fewer than 8.
     * @param offset Index of the first pixel of the area in {@code target}.
     * @param predictions Gets the predictions of the whole block, area by area.
     * @param column Position of the area in the block. Only necessary for {@code predictions}, like the other three.
     * @param blockWidth Size of the whole block.
     */
    void warped(WarpModel model, byte[] source, int position, int stride, int fractionX, int fractionY, int height, byte[] target, int offset, int targetStride, long[] predictions, int column, int row, int blockWidth, int blockHeight);

    /** Mixes two predictions, and both count the same (COMPOUND_AVERAGE). */
    void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height);

    /** Mixes the pixels of two reference frames, and both count the same (COMPOUND_AVERAGE). That's for blocks where both motion vectors point to whole pixels. The result is the average, rounded up. */
    void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height);

    /**
     * Mixes two predictions. The one whose reference frame is closer in time counts more (COMPOUND_DISTANCE).
     *
     * @param weight Weight of the first prediction in 1/16, from {@link InterFrameInfo#forwardWeights}. The second one gets the rest.
     */
    void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height);

    /**
     * Mixes two predictions with another weight for every pixel (COMPOUND_WEDGE and COMPOUND_DIFFWTD).
     *
     * @param mask The weights of the first prediction, one byte from 0 to 64 per pixel. The second one gets the rest up to 64.
     */
    void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height);

    /**
     * Creates the luma mask for COMPOUND_DIFFWTD (section 7.11.3.12 of the specification). The first prediction gets a weight of 38 where both are similar. The more they differ, the higher it is, up to 64.
     *
     * @param inverse If the second prediction gets these weights instead of the first one (mask_type).
     * @param mask Gets one byte per pixel, for {@link #masked}.
     * @param width A multiple of 8.
     */
    void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height);

    /**
     * Blends the pixels of a second prediction into a block with one weight per pixel, for inter-intra blocks (section 7.11.3.14) and for the overlaps with the blocks on the left.
     *
     * @param offset Index of the first pixel of the block.
     * @param second The pixels of the second prediction, starting at index 0.
     * @param mask The weights of the second prediction, one byte from 0 to 64 per pixel. The pixels of the block get the rest up to 64. It's always possible to read 8 bytes at once.
     * @param maskStride Distance between two rows of weights. 0 if all rows have the same weights.
     */
    void blend(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] mask, int maskStride, int width, int height);

    /**
     * Blends the pixels of a second prediction into a block with one weight per row, for the overlaps with the blocks above (section 7.11.3.10). The parameters are the ones of {@link #blend}.
     *
     * @param weights The weight of the second prediction for every row.
     */
    void blendRows(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] weights, int width, int height);

}
