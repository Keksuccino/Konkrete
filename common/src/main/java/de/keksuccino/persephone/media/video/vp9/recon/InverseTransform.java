package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;

/**
 * The inverse transforms (section 8.7 of the specification). They turn the coefficients of a transform block into the residual, which is the difference between the prediction and the real pixels, and
 * add it to the prediction. One object per thread, because it has scratch memory.<br><br>
 *
 * A block gets transformed in two steps, first all of its rows and then all columns of the result. There are three kinds of 1D transforms:
 * <ul>
 *     <li>The DCT, for most blocks ({@link InverseDct}).</li>
 *     <li>The ADST, only for luma of intra blocks up to 16x16 ({@link InverseAdst}). The intra mode decides if the rows, the columns or both use it.</li>
 *     <li>The Walsh-Hadamard transform, only for lossless frames ({@link de.keksuccino.persephone.media.video.decoder.pixel.InverseWalshHadamard}).</li>
 * </ul>
 * {@link InverseTransform4x4} has its own versions of the first two for the smallest blocks.<br><br>
 *
 * Most blocks have few coefficients, all of them near the top left corner. So everything here depends on the last row and column with coefficients: rows without any coefficient get skipped, and the
 * 1D transforms have shorter versions for inputs that end with zeros.<br><br>
 *
 * The transforms are the same for all bit depths, only the values get larger. In valid streams, they need at most 8 bits more than a pixel. {@link Lanes#round14} has space for 18 bits, which is enough for
 * pixels with 8 and 10 bits. Larger values give wrong pixels, but nothing worse, and nothing checks that. The subclasses know how to add the result to the pixels, and what to do with 12 bits.
 */
abstract class InverseTransform implements ResidualKernels {

    /**
     * Where a coefficient goes: the index in {@link #coefficients} times 64, plus the shift of the value in the long there. The indexes are the transform size and the position of the coefficient in
     * the block (row by row).
     */
    private static final int[][] PLACES = {createPlaces(2), createPlaces(3), createPlaces(4), createPlaces(5)};

    /**
     * The coefficients as input of the row transforms, in the format of {@link Lanes}: groups of 8 rows after each other, long {@code n} of a column has the rows {@code 2n} and {@code 2n + 1}
     * of the group. Always zero between two blocks.
     */
    private final long[] coefficients = new long[4 * 4 * 32];
    /** Output of a 1D transform. */
    private final long[] transformed = new long[4 * 32];
    /** Input of the column transforms: 8 columns after each other, with four longs per row in the format of {@link #addColumns}. */
    private final long[] intermediate = new long[4 * 4 * 32];
    /** 2 or 4: how many columns are between the two in one long, for the column transforms. */
    private final int pairDistance;

    /**
     * @param pairDistance Which two columns share a long in {@link #addColumns}: 4 for the columns {@code n} and {@code n + 4}, 2 for {@code n} and {@code n + 2}.
     */
    InverseTransform(int pairDistance) {
        this.pairDistance = pairDistance;
    }

    private static int[] createPlaces(int sizeLog2) {
        int[] places = new int[1 << (2 * sizeLog2)];
        for (int i = 0; i < places.length; i++) {
            int row = i >> sizeLog2;
            int column = i & ((1 << sizeLog2) - 1);
            int index = ((row >> 3) << (sizeLog2 + 2)) + Lanes.INPUT_POSITIONS[sizeLog2][column] + ((row >> 1) & 3);
            places[i] = (index << 6) | ((row & 1) << 5);
        }
        return places;
    }

    /** The value of a coefficient in the command stream. */
    abstract int value(int command);

    /**
     * Transforms a lossless block of 4x4 pixels with the Walsh-Hadamard transform and adds the result to the prediction. The parameters are the same as the ones of {@link #add}.
     */
    abstract void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride);

    /** Adds the same value to all pixels of a square block and clips the results, like all of these methods. */
    abstract void addToBlock(int value, byte[] pixels, int offset, int stride, int size);

    /** Adds the same value to all pixels of a row. */
    abstract void addToRow(int value, byte[] pixels, int offset, int width);

    /**
     * Adds the output of the column transforms to 8 columns of pixels.
     *
     * @param residual Four longs per row in the format of {@link Lanes}, starting with the first row. With a pair distance of 4, long {@code n} has the columns {@code n} and {@code n + 4}. With 2, the
     *                 longs have the columns 0 and 2, 1 and 3, 4 and 6, 5 and 7.
     * @param column Number of the first of these columns in the block.
     * @param offset Index of the first byte of the block.
     * @param shift How many bits the residual still has to get shifted to the right: 5 for blocks with 8x8 pixels, 6 for larger ones.
     */
    abstract void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift);

    /**
     * Adds the same residual to every row of 8 columns of pixels.
     *
     * @param residual The four longs of a row, see {@link #addColumns}.
     */
    abstract void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height, int shift);

    /**
     * Adds the output of the column transforms to a block with 4x4 pixels.
     *
     * @param residual Four longs per row, but only the first two of them get used, for the columns 0 and 2, and 1 and 3. The values still have to get shifted to the right by 4 bits.
     */
    abstract void addBlock4x4(long[] residual, byte[] pixels, int offset, int stride);

    @Override
    public void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride) {
        if (lossless) {
            this.addLossless(commands, position, count, pixels, offset, stride);
            return;
        }
        if ((count == 1) && (txType == Vp9Constants.DCT_DCT) && ((commands[position] >>> BlockCommands.COEFFICIENT_POSITION_SHIFT) == 0)) {
            // Only the DC coefficient, so all pixels get the same value
            int value = round14(round14(this.value(commands[position])));
            this.addToBlock(round(value, shift(txSize)), pixels, offset, stride, 4 << txSize);
            return;
        }
        int sizeLog2 = txSize + 2;
        long[] coefficients = this.coefficients;
        int[] places = PLACES[txSize];
        // The highest position of a coefficient, and the bits of all positions together
        int last = 0;
        int used = 0;
        for (int n = position, end = position + count; n < end; n++) {
            int command = commands[n];
            int coefficient = command >>> BlockCommands.COEFFICIENT_POSITION_SHIFT;
            int place = places[coefficient];
            // Shifts of a long only use the lowest 6 bits
            coefficients[place >> 6] += (long) this.value(command) << place;
            last = Math.max(last, coefficient);
            used |= coefficient;
        }
        boolean adstColumns = (txType & Vp9Constants.ADST_DCT) != 0;
        boolean adstRows = (txType & Vp9Constants.DCT_ADST) != 0;
        if (txSize == Vp9Constants.TX_4X4) {
            InverseTransform4x4.transform(coefficients, adstRows, adstColumns);
            this.addBlock4x4(coefficients, pixels, offset, stride);
            InverseTransform4x4.clear(coefficients);
            return;
        }
        int lastRow = last >> sizeLog2;
        int rows = lastRow + 1;
        // Both are powers of two that are high enough for all coefficients
        int horizontalInputs = powerAbove(used & ((1 << sizeLog2) - 1));
        int verticalInputs = powerAbove(lastRow);
        if ((horizontalInputs == 1) && !adstRows) {
            this.addEqualColumns(verticalInputs, sizeLog2, adstColumns, pixels, offset, stride);
        } else {
            this.transformRows(rows, verticalInputs, sizeLog2, adstRows, horizontalInputs);
            this.transformColumns(verticalInputs, sizeLog2, adstColumns, pixels, offset, stride);
        }
    }

    /** Divides by a power of two and rounds to the nearest number (Round2). */
    static int round(int value, int bits) {
        return (value + (1 << (bits - 1))) >> bits;
    }

    /** What a DCT does with its first input if all others are 0. The product doesn't fit into 32 bits with 12 bits per pixel. */
    private static int round14(int value) {
        return (int) (((value * 11585L) + 8192L) >> 14);
    }

    /** The shift after the column transforms: 4, 5, 6 and 6. */
    static int shift(int txSize) {
        return Math.min(4 + txSize, 6);
    }

    /** The lowest power of two that is higher than the value. */
    private static int powerAbove(int value) {
        return (value == 0) ? 1 : (Integer.highestOneBit(value) << 1);
    }

    /** How many inputs have to be valid: some of the transforms read 4 of them even if there are fewer. */
    private static int readInputs(int inputs) {
        return Math.max(inputs, 4);
    }

    private static void transform(boolean adst, long[] in, int i, long[] out, int pairs, int sizeLog2, int inputs) {
        if (adst) {
            InverseAdst.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        } else {
            InverseDct.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        }
    }

    /**
     * Only the first column has coefficients, so all columns of the result are the same.
     */
    private void addEqualColumns(int inputs, int sizeLog2, boolean adst, byte[] pixels, int offset, int stride) {
        int[] rowPositions = Lanes.INPUT_POSITIONS[sizeLog2];
        for (int row = 0; row < readInputs(inputs); row += 2) {
            int index = ((row >> 3) << (sizeLog2 + 2)) + ((row >> 1) & 3);
            long values = Lanes.round14(this.coefficients[index] * 11585);
            this.coefficients[index] = 0L;
            this.intermediate[rowPositions[row]] = (int) values;
            this.intermediate[rowPositions[row + 1]] = (values - (int) values) >> 32;
        }
        transform(adst, this.intermediate, 0, this.transformed, 1, sizeLog2, inputs);
        int size = 1 << sizeLog2;
        int shift = shift(sizeLog2 - 2);
        for (int y = 0; y < size; y++) {
            this.addToRow(round((int) this.transformed[y * 4], shift), pixels, offset + (y * stride), size);
        }
    }

    /**
     * Transforms the rows and stores the results as input of the column transforms.
     */
    private void transformRows(int rows, int verticalInputs, int sizeLog2, boolean adst, int inputs) {
        int[] rowPositions = Lanes.INPUT_POSITIONS[sizeLog2];
        for (int group = 0; group < rows; group += 8) {
            int pairs = Math.min((rows - group + 1) >> 1, 4);
            int position = group << (sizeLog2 - 1);
            transform(adst, this.coefficients, position, this.transformed, pairs, sizeLog2, inputs);
            this.clearCoefficients(position, sizeLog2, inputs);
            for (int pair = 0; pair < pairs; pair++) {
                int row = group + (2 * pair);
                this.storeRows(pair, rowPositions[row], rowPositions[row + 1], sizeLog2);
            }
        }
        long[] intermediate = this.intermediate;
        for (int row = (rows + 1) & ~1, end = readInputs(verticalInputs); row < end; row++) {
            for (int column = 0, index = rowPositions[row]; column < (1 << sizeLog2); column += 8, index += 4 << sizeLog2) {
                intermediate[index] = 0L;
                intermediate[index + 1] = 0L;
                intermediate[index + 2] = 0L;
                intermediate[index + 3] = 0L;
            }
        }
    }

    private void clearCoefficients(int position, int sizeLog2, int columns) {
        long[] coefficients = this.coefficients;
        int[] columnPositions = Lanes.INPUT_POSITIONS[sizeLog2];
        for (int column = 0; column < columns; column++) {
            int index = position + columnPositions[column];
            coefficients[index] = 0L;
            coefficients[index + 1] = 0L;
            coefficients[index + 2] = 0L;
            coefficients[index + 3] = 0L;
        }
    }

    /**
     * Stores two transformed rows as input of the column transforms, which need two columns in every long instead of two rows.
     *
     * @param target0 Where the first row belongs in the first 8 columns of {@link #intermediate}.
     * @param target1 Where the second row belongs there.
     */
    private void storeRows(int pair, int target0, int target1, int sizeLog2) {
        long[] transformed = this.transformed;
        long[] intermediate = this.intermediate;
        int targetStep = 4 << sizeLog2;
        // The columns of a pair, and the ones that are on the left side of the pairs 2 and 3: the columns 2 and 3, or 4 and 5
        int distance = this.pairDistance * 4;
        int skipped = 16 - distance;
        for (int source = pair, end = pair + (4 << sizeLog2); source < end; source += 32, target0 += targetStep, target1 += targetStep) {
            for (int n = 0; n < 4; n++) {
                int column = source + (4 * n) + ((n >> 1) * skipped);
                long left = transformed[column];
                long right = transformed[column + distance];
                long low = (int) left;
                intermediate[target0 + n] = low + (right << 32);
                // Subtracting the signed low value also gives back what it borrowed from the high one
                intermediate[target1 + n] = ((left - low) >> 32) + (right - (int) right);
            }
        }
    }

    private void transformColumns(int inputs, int sizeLog2, boolean adst, byte[] pixels, int offset, int stride) {
        long[] transformed = this.transformed;
        int size = 1 << sizeLog2;
        int shift = shift(sizeLog2 - 2);
        // With only one input, all rows of the result are the same, so a single one is enough
        boolean equalRows = (inputs == 1) && !adst;
        for (int column = 0; column < size; column += 8) {
            transform(adst, this.intermediate, column << (sizeLog2 - 1), transformed, 4, equalRows ? 0 : sizeLog2, inputs);
            if (equalRows) {
                this.addEqualRows(transformed, column, pixels, offset, stride, size, shift);
            } else {
                this.addColumns(transformed, column, pixels, offset, stride, size, shift);
            }
        }
    }

}
