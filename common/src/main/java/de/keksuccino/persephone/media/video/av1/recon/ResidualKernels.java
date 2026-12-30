package de.keksuccino.persephone.media.video.av1.recon;

/**
 * Turns coefficients into pixels. There is one implementation per size of a pixel in the memory. One object per thread, because they have scratch memory.
 */
interface ResidualKernels {

    /**
     * Reads the coefficients of a transform block from the command stream, transforms them and adds the result to the prediction (section 7.13 of the specification).
     *
     * @param commands The command stream, with coefficients in the format of {@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands}. Broken videos can have any values that fit into the format.
     * @param position Index of the first coefficient.
     * @param count Number of coefficients, at least 1.
     * @param txSize A TX size of {@link de.keksuccino.persephone.media.video.av1.Av1Constants}. Only the pixels of the block itself may get written.
     * @param lossless True to use the Walsh-Hadamard transform instead of {@code txType}.
     * @param offset Index of the first byte of the first pixel of the block.
     * @param stride Distance between two rows in bytes.
     */
    void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride);

}
