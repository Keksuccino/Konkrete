package de.keksuccino.persephone.media.video.vp9.recon;

/**
 * Turns coefficients into pixels. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.
 */
interface ResidualKernels {

    /**
     * Reads the coefficients of a transform block from the command stream, transforms them and adds the result to the prediction.
     *
     * @param commands The command stream, with coefficients in the format of {@link de.keksuccino.persephone.media.video.vp9.parse.BlockCommands}.
     * @param position Index of the first coefficient.
     * @param count Number of coefficients, at least 1.
     * @param lossless True to use the Walsh-Hadamard transform instead of {@code txType}.
     * @param offset Index of the first byte of the first pixel of the block.
     * @param stride Distance between two rows in bytes.
     */
    void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride);

}
