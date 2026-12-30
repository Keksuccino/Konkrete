package de.keksuccino.persephone.media.video.vp9.recon;

/**
 * The calculations with pixels that {@link IntraReconstructor} needs. There is one implementation per size of a pixel in the memory. One object per thread, because they can have scratch
 * memory.<br><br>
 *
 * Offsets, strides and steps count bytes, and sizes count pixels. All blocks are squares of 4x4 to 32x32 pixels.<br><br>
 *
 * The edges of a block are the row above it and the column on its left. The next pixel of the column comes after {@code leftStep} bytes. The corner is the pixel right in front of the row above. Edges
 * can be in the picture itself, or in scratch memory if some of their pixels don't exist.
 */
interface IntraKernels {

    /** Index of the first pixel of the row above in its scratch memory, so there is room for the corner. */
    int EDGE_START = 8;

    /**
     * Writes the corner and the row above a block into scratch memory, at {@link #EDGE_START}. For blocks with 4x4 pixels, the row has 8 pixels.
     *
     * @param above Contains the row above the block. Doesn't get read if {@code haveAbove} is false.
     * @param haveAbove If the row exists. Otherwise, its pixels and the corner are a bit darker than the middle of the brightness range.
     * @param haveLeft If the block has pixels on its left. Otherwise, the corner is a bit brighter than the middle.
     * @param available How many pixels of the row exist, at least 4. All pixels after them get the value of the last one.
     */
    void completeAbove(byte[] above, int aboveOffset, boolean haveAbove, boolean haveLeft, int size, int available, byte[] scratch);

    /**
     * Writes the column on the left of a block into scratch memory, where the pixels follow each other without gaps.
     *
     * @param left Contains the column. Doesn't get read if {@code haveLeft} is false.
     * @param haveLeft If the column exists. Otherwise, its pixels are a bit brighter than the middle of the brightness range.
     * @param available How many pixels of the column exist, at least 4. All pixels after them get the value of the last one.
     */
    void completeLeft(byte[] left, int leftOffset, int leftStep, boolean haveLeft, int size, int available, byte[] scratch);

    /**
     * DC_PRED: all pixels get the average of the edges, or the middle of the brightness range if there are none.
     *
     * @param haveAbove If false, {@code above} doesn't get read.
     * @param haveLeft If false, {@code left} doesn't get read.
     */
    void dc(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft);

    /** V_PRED: every pixel is the one above the block. */
    void vertical(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset);

    /** H_PRED: every pixel is the one on the left of the block. */
    void horizontal(byte[] target, int offset, int stride, int size, byte[] left, int leftOffset, int leftStep);

    /** TM_PRED: every pixel is the one above the block plus the difference between the one on the left of the block and the corner. */
    void trueMotion(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

    /**
     * The modes with an angle.
     *
     * @param mode D45_PRED to D63_PRED.
     * @param above D45_PRED and D63_PRED read 8 pixels for blocks with 4x4 pixels.
     */
    void directional(byte[] target, int offset, int stride, int size, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep);

}
