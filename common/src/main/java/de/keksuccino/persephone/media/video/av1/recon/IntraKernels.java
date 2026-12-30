package de.keksuccino.persephone.media.video.av1.recon;

/**
 * The calculations with pixels that {@link IntraReconstructor} needs. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.<br><br>
 *
 * Offsets, strides and steps count bytes, and sizes count pixels. The sizes are powers of two from 4 to 64, and one of them can be up to 4 times as large as the other one. Only the pixels of the block itself may
 * get written.<br><br>
 *
 * The edges of a block are the row above it and the column on its left. The next pixel of the column comes after {@code leftStep} bytes. The corner is the pixel right in front of the row above. Edges can be in
 * the picture itself, in saved rows, or in scratch memory if some of their pixels don't exist. All of these arrays have at least 8 more bytes before and after the edge, so it's fine to read a few pixels too
 * many.
 */
interface IntraKernels {

    /** Index of the first pixel of both edges in their scratch memory, so there is room for the corner. */
    int EDGE_START = 8;

    /**
     * Writes both edges and the corner into scratch memory, for blocks without all of their neighbor pixels (AboveRow and LeftCol of section 7.11.2 of the specification). If only one edge exists, its first pixel
     * replaces the corner and all pixels of the other edge. If there are none, the corner gets the middle of the brightness range, the row above 1 less and the column on the left 1 more.
     *
     * @param above Contains the row above the block. Doesn't get read if {@code haveAbove} is false.
     * @param left Contains the column on the left of the block. Doesn't get read if {@code haveLeft} is false.
     * @param availableWidth How many pixels of the row above are inside of the frame, may be more than the width. All pixels after them get the value of the last one.
     * @param availableHeight The same for the column on the left.
     * @param aboveScratch Gets the row above at {@link #EDGE_START}, with the corner in front of it.
     * @param leftScratch Gets the column on the left at {@link #EDGE_START}, where the pixels follow each other without gaps.
     */
    void completeEdges(byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, int width, int height, boolean haveAbove, boolean haveLeft, int availableWidth, int availableHeight, byte[] aboveScratch, byte[] leftScratch);

    /**
     * DC_PRED: all pixels get the average of the edges, or the middle of the brightness range if there are none.
     *
     * @param haveAbove If false, {@code above} doesn't get read.
     * @param haveLeft If false, {@code left} doesn't get read.
     */
    void dc(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft);

    /** V_PRED: every pixel is the one above the block. */
    void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset);

    /** H_PRED: every pixel is the one on the left of the block. */
    void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep);

    /** SMOOTH_PRED: the average of {@link #smoothVertical} and {@link #smoothHorizontal}, but only rounded once. */
    void smooth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /** SMOOTH_V_PRED: interpolates between the row above and the last pixel of the column on the left. */
    void smoothVertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /** SMOOTH_H_PRED: interpolates between the column on the left and the last pixel of the row above. */
    void smoothHorizontal(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /** PAETH_PRED: every pixel is the one on the left, the one above or the corner, whichever is the closest to {@code left + above - corner} (section 7.11.2.2). */
    void paeth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /**
     * The recursive prediction of blocks with use_filter_intra (section 7.11.2.3). They have up to 32x32 pixels.
     *
     * @param mode filter_intra_mode, 0 to 4.
     */
    void recursive(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /**
     * The modes with an angle (section 7.11.2.4). This one completes its edges on its own, so they never come from scratch memory. The column on the left always gets read from the target.
     *
     * @param angle Where the pixels come from, in degrees (pAngle). Below 90, that's from the top right, so only the row above gets used. Between 90 and 180, it's from the top left with both edges. Above 180,
     *              it's from the bottom left, so only the column on the left gets used. <b>90 and 180 aren't allowed</b>, {@link #vertical} and {@link #horizontal} are for them.
     * @param aboveCount How many pixels of the row above exist. Up to width + height for angles below 90, otherwise up to the width.
     * @param leftCount How many pixels of the column on the left exist. Up to width + height for angles above 180, otherwise up to the height.
     * @param filterEdges If the edges get filtered or upsampled first, see {@link IntraEdge#selectFilter} (enable_intra_edge_filter).
     * @param smooth If a neighbor block uses a smooth mode.
     */
    void directional(byte[] target, int offset, int stride, int width, int height, int angle, byte[] above, int aboveOffset, int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft, boolean filterEdges, boolean smooth);

    /**
     * Reads the luma pixels of a block for {@link #chromaFromLuma} and keeps them until the next call. The sizes count chroma pixels, up to 32x32.
     *
     * @param shiftX 1 if a chroma pixel is as wide as two luma pixels, otherwise 0. It gets the average of its luma pixels then.
     * @param shiftY 1 if a chroma pixel is as high as two luma pixels, otherwise 0.
     * @param availableWidth How much of the width has luma pixels, a multiple of 4. The last ones get repeated for the rest. It may be larger than the width.
     * @param availableHeight The same for the height.
     */
    void loadLuma(byte[] luma, int offset, int stride, int shiftX, int shiftY, int width, int height, int availableWidth, int availableHeight);

    /**
     * UV_CFL_PRED: every pixel is the value of {@link #dc} plus the difference between its luma pixel and the average luma of the block, multiplied with {@code alpha} (section 7.11.5). The block has the size of
     * the last {@link #loadLuma}.
     *
     * @param alpha How much the chroma pixels change with the luma pixels, from -16 to 16 in units of 1/8 (CflAlphaU or CflAlphaV).
     */
    void chromaFromLuma(byte[] target, int offset, int stride, int width, int height, int alpha, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft);

    /**
     * Predicts a transform block of a palette block, which has a list of up to 8 colors and the number of a color for every pixel. {@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands} describes
     * the format of both.
     *
     * @param commands The command stream.
     * @param colors Index of the first int with the colors.
     * @param map Index of the int in the color map with the first pixel of the transform block.
     * @param mapStride Number of ints in every row of the color map.
     * @param secondHalf True if the transform block starts at the fifth pixel of that int. Only blocks with a width of 4 can do that.
     */
    void palette(byte[] target, int offset, int stride, int width, int height, int[] commands, int colors, int map, int mapStride, boolean secondHalf);

}
