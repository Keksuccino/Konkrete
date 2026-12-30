package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;
import java.util.Arrays;

/**
 * The inverse transforms of AV1 (section 7.13 of the specification). The video doesn't store the difference between the prediction and the real pixels (the residual) directly. It has coefficients, which
 * tell how much of certain patterns is in there, from coarse to fine ones. The inverse transform turns them back into pixels and adds them to the prediction. One object per thread, because it has scratch
 * memory.<br><br>
 *
 * It first transforms all rows and then all columns, and each of them can use another kind of transform:
 * <ul>
 *     <li>DCT: patterns made of cosine waves.</li>
 *     <li>ADST: patterns that get stronger from one side to the other. That fits if the prediction gets worse with the distance to the edge that it comes from. The FLIPADST
 *     types are the same with swapped sides.</li>
 *     <li>Identity: no transform, the coefficients only get scaled.</li>
 * </ul>
 * Lossless blocks use the Walsh-Hadamard transform instead.<br><br>
 *
 * Most blocks have few coefficients, all of them near the top left corner. So everything here depends on the last row and column with coefficients: the rows after the last
 * one get skipped, and the 1D transforms have shorter versions for inputs that end with zeros.<br><br>
 *
 * The specification clamps the values in the middle of the transforms. The fast code can't do that, but the sum of the absolute coefficients is an upper limit for every
 * value in there, so it shows if clamping could ever make a difference. The few blocks where it could go to {@link ClampingInverseTransform}.<br><br>
 *
 * The transforms are the same for all bit depths. More bits per pixel only make the values larger, and even with 12 bits, they fit into the 32 bits that {@link Lanes} has for each of them. The
 * subclasses know how to add the result to the pixels.
 */
abstract class InverseTransform implements ResidualKernels {

    /** How many bits the output of the column transforms gets shifted to the right at the end (colShift). */
    static final int SHIFT = 4;

    static final int DCT = 0;
    static final int ADST = 1;
    static final int IDENTITY = 2;
    private static final long LOW = 0xFFFFFFFFL;
    /** Larger than the sum of the row and the column of all coefficients in the largest block. */
    private static final int NO_DIAGONALS = 128;

    /** The kind of the row transform for every transform type. */
    private static final int[] HORIZONTAL = {DCT, DCT, ADST, ADST, DCT, ADST, ADST, ADST, ADST, IDENTITY, IDENTITY, DCT, IDENTITY, ADST, IDENTITY, ADST};
    /** The kind of the column transform for every transform type. */
    private static final int[] VERTICAL = {DCT, ADST, DCT, ADST, ADST, DCT, ADST, ADST, ADST, IDENTITY, DCT, IDENTITY, ADST, IDENTITY, ADST, IDENTITY};
    /** Bit masks of the transform types with FLIPADST. */
    private static final int FLIPPED_ROWS = (1 << Av1Constants.FLIPADST_DCT) | (1 << Av1Constants.FLIPADST_ADST) | (1 << Av1Constants.V_FLIPADST) | (1 << Av1Constants.FLIPADST_FLIPADST);
    private static final int FLIPPED_COLUMNS = (1 << Av1Constants.DCT_FLIPADST) | (1 << Av1Constants.ADST_FLIPADST) | (1 << Av1Constants.H_FLIPADST) | (1 << Av1Constants.FLIPADST_FLIPADST);
    /** Transform_Row_Shift: how many bits the results of the row transforms get shifted to the right, for every transform size. */
    private static final int[] ROW_SHIFT = {0, 1, 2, 2, 2, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2};
    /** The factors of the identity transforms with 12 fractional bits, by log2 of the size. */
    private static final int[] IDENTITY_SCALE = {0, 0, 5793, 8192, 11586, 16384};
    /**
     * Where a coefficient belongs in {@link #coefficients}: {@code [base 2 logarithm of the width][position of the coefficient]} is {@code index << 6 | shift}. The shift is 32 for the upper half of the long,
     * otherwise 0. Shifting a long by the whole entry does the same, because Java only uses the lowest 6 bits of the distance.
     */
    private static final char[][] PLACES = createPlaces();

    /**
     * No value inside of a DCT or ADST can get larger than the sum of the absolute inputs plus the rounding errors. They are 1046 at most for both passes together (with 64x32), and this is a bit more.
     */
    private static final int MAX_ROUNDING_ERROR = 1267;

    /** The highest values that the specification allows inside of the row transforms and inside of the column transforms (rowClampRange and colClampRange). */
    private final int rowMaximum;
    private final int columnMaximum;
    /** The highest sum of the absolute coefficients that never reaches these two. */
    private final int rowLimit;
    private final int columnLimit;
    /** 2 or 4: how many columns are between the two in one long, for the column transforms. */
    private final int pairDistance;

    /**
     * The coefficients as input of the row transforms, in the format of {@link Lanes}: groups of 8 rows after each other, long {@code n} of a column has the rows {@code 2n} and {@code 2n + 1} of the
     * group. Always zero between two blocks.
     */
    private final long[] coefficients = new long[4 * 4 * 64];
    /** Output of a 1D transform. */
    private final long[] transformed = new long[4 * 64];
    /**
     * Input of the column transforms: 8 columns after each other, with four longs per row in the format of {@link #addColumns}. Blocks with a width of 4 only use two longs per row, with the columns
     * {@code n} and {@code n + 2}.
     */
    private final long[] intermediate = new long[8 * 4 * 64];
    /** The sums of the absolute coefficients of every row, only for {@link #areRowsBelowLimit}. */
    private final int[] rowSums = new int[32];
    private final ClampingInverseTransform clamping = new ClampingInverseTransform();

    /**
     * @param pairDistance Which two columns share a long in {@link #addColumns}: 4 for the columns {@code n} and {@code n + 4}, 2 for {@code n} and {@code n + 2}.
     */
    InverseTransform(int bitDepth, int pairDistance) {
        this.rowMaximum = (1 << (bitDepth + 7)) - 1;
        this.columnMaximum = (1 << Math.max(bitDepth + 5, 15)) - 1;
        this.rowLimit = this.rowMaximum - MAX_ROUNDING_ERROR;
        this.columnLimit = this.columnMaximum - MAX_ROUNDING_ERROR;
        this.pairDistance = pairDistance;
    }

    private static char[][] createPlaces() {
        char[][] places = new char[7][];
        for (int widthLog2 = 2; widthLog2 <= 6; widthLog2++) {
            int columns = Math.min(1 << widthLog2, 32);
            places[widthLog2] = new char[columns * 32];
            for (int row = 0; row < 32; row++) {
                for (int column = 0; column < columns; column++) {
                    int index = ((row >> 3) << (widthLog2 + 2)) + Lanes.INPUT_POSITIONS[widthLog2][column] + ((row >> 1) & 3);
                    places[widthLog2][(row * columns) + column] = (char) ((index << 6) | ((row & 1) << 5));
                }
            }
        }
        return places;
    }

    /**
     * Transforms a lossless block of 4x4 pixels with the Walsh-Hadamard transform and adds the result to the prediction. The parameters are the same as the ones of {@link #add}.
     */
    abstract void addLossless(int[] commands, int position, int count, byte[] pixels, int offset, int stride);

    /**
     * Adds a value to a single pixel and clips the result, like all of these methods.
     *
     * @param offset Index of the first byte of the row.
     * @param x Number of the pixel in the row.
     */
    abstract void addToPixel(int value, byte[] pixels, int offset, int x);

    /** Adds the same value to all pixels of a block. */
    abstract void addToBlock(int value, byte[] pixels, int offset, int stride, int width, int height);

    /** Adds the same value to all pixels of a row. */
    abstract void addToRow(int value, byte[] pixels, int offset, int width);

    /**
     * Adds the output of the column transforms to 8 columns of pixels.
     *
     * @param residual Four longs per row in the format of {@link Lanes}, starting with the first row. With a pair distance of 4, long {@code n} has the columns {@code n} and {@code n + 4}. With 2, the
     *                 longs have the columns 0 and 2, 1 and 3, 4 and 6, 5 and 7. The values aren't shifted by {@link #SHIFT} yet, and they are in the range of the column transforms.
     * @param column Number of the first of these columns in the block.
     * @param offset Index of the first byte of the row that gets the first row of the residual.
     * @param stride Distance to the pixels for the next row of the residual. It's negative to turn the residual upside down.
     * @param height A multiple of 4.
     */
    abstract void addColumns(long[] residual, int column, byte[] pixels, int offset, int stride, int height);

    /**
     * Adds the same residual to every row of 8 columns of pixels.
     *
     * @param residual The four longs of a row, see {@link #addColumns}.
     */
    abstract void addEqualRows(long[] residual, int column, byte[] pixels, int offset, int stride, int height);

    /**
     * Adds the output of the column transforms to a block with a width of 4. Works like {@link #addColumns}, but the first two longs of a row always have the columns 0 and 2, and 1 and 3.
     *
     * @param step Distance to the next row in the residual: 4, or 0 if all rows are the same.
     */
    abstract void addColumns4(long[] residual, int step, byte[] pixels, int offset, int stride, int height);

    @Override
    public final void add(int[] commands, int position, int count, int txSize, int txType, boolean lossless, byte[] pixels, int offset, int stride) {
        if (lossless) {
            this.addLossless(commands, position, count, pixels, offset, stride);
            return;
        }
        int widthLog2 = Av1Tables.TX_WIDTH_LOG2[txSize];
        int heightLog2 = Av1Tables.TX_HEIGHT_LOG2[txSize];
        int rowShift = ROW_SHIFT[txSize];
        if (txType == Av1Constants.IDTX) {
            this.addIdentity(commands, position, count, widthLog2, heightLog2, rowShift, pixels, offset, stride);
        } else if ((count == 1) && (txType == Av1Constants.DCT_DCT) && ((commands[position] >>> BlockCommands.COEFFICIENT_POSITION_SHIFT) == 0)) {
            // The specification clamps the value between the two steps. That's not necessary here: everything that's so large changes the pixels so much that they get clipped anyway.
            int value = scaleInput(value(commands[position]), widthLog2, heightLog2);
            value = (round(value * 2896, 12) + ((1 << rowShift) >> 1)) >> rowShift;
            value = round(round(value * 2896, 12), SHIFT);
            this.addToBlock(value, pixels, offset, stride, 1 << widthLog2, 1 << heightLog2);
        } else {
            this.addTransformed(commands, position, count, widthLog2, heightLog2, rowShift, txType, pixels, offset, stride);
        }
    }

    /** The value of a coefficient in the command stream. */
    static int value(int command) {
        int positionBits = Integer.SIZE - BlockCommands.COEFFICIENT_POSITION_SHIFT;
        return (command << positionBits) >> positionBits;
    }

    /** Round2 of the specification: divides by {@code 1 << bits} and rounds. */
    static int round(int value, int bits) {
        return (value + (1 << (bits - 1))) >> bits;
    }

    /** The same for products, which don't fit into 32 bits with 12 bits per pixel. */
    static int round(long value, int bits) {
        return (int) ((value + (1L << (bits - 1))) >> bits);
    }

    /** Blocks that are twice as wide as high, or the other way around, scale their coefficients with 1 / sqrt(2). */
    static int scaleInput(int coefficient, int widthLog2, int heightLog2) {
        return (Math.abs(widthLog2 - heightLog2) == 1) ? round(coefficient * 2896, 12) : coefficient;
    }

    /** The inverse identity transforms (sections 7.13.2.11 to 7.13.2.14) for a single value. */
    static int scaleIdentity(int value, int sizeLog2) {
        return round((long) value * IDENTITY_SCALE[sizeLog2], 12);
    }

    /**
     * IDTX: every coefficient only changes a single pixel. Clamping between the rows and the columns isn't necessary for the same reason as in {@link #add}.
     */
    private void addIdentity(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, byte[] pixels, int offset, int stride) {
        int columnMask = (1 << widthLog2) - 1;
        int rowRound = (1 << rowShift) >> 1;
        for (int n = position; n < (position + count); n++) {
            int command = commands[n];
            int value = scaleIdentity(scaleInput(value(command), widthLog2, heightLog2), widthLog2);
            value = round(scaleIdentity((value + rowRound) >> rowShift, heightLog2), SHIFT);
            int index = command >>> BlockCommands.COEFFICIENT_POSITION_SHIFT;
            this.addToPixel(value, pixels, offset + ((index >> widthLog2) * stride), index & columnMask);
        }
    }

    private void addTransformed(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, int txType, byte[] pixels, int offset, int stride) {
        long[] coefficients = this.coefficients;
        char[] places = PLACES[widthLog2];
        boolean scale = Math.abs(widthLog2 - heightLog2) == 1;
        int sum = 0;
        int lastIndex = 0;
        int usedBits = 0;
        for (int n = position, end = position + count; n < end; n++) {
            int command = commands[n];
            int value = value(command);
            if (scale) value = round(value * 2896, 12);
            int index = command >>> BlockCommands.COEFFICIENT_POSITION_SHIFT;
            int place = places[index];
            coefficients[place >> 6] += (long) value << place;
            sum += Math.abs(value);
            lastIndex = Math.max(lastIndex, index);
            usedBits |= index;
        }
        int horizontal = HORIZONTAL[txType];
        int vertical = VERTICAL[txType];
        boolean flipRows = ((FLIPPED_ROWS >> txType) & 1) != 0;
        boolean flipColumns = ((FLIPPED_COLUMNS >> txType) & 1) != 0;
        boolean identity = (horizontal == IDENTITY) || (vertical == IDENTITY);
        // The row shift makes the values smaller before they get to the columns, and an identity transform makes them larger, no matter if it's the one of the rows or the one of the columns
        int shiftedLimit = this.columnLimit << rowShift;
        if (identity) shiftedLimit = (int) (((long) shiftedLimit << 12) / IDENTITY_SCALE[(horizontal == IDENTITY) ? widthLog2 : heightLog2]);
        int limit = Math.min(this.rowLimit, shiftedLimit);
        if (((widthLog2 + heightLog2) == 4) && (sum <= limit)) {
            InverseTransform4x4.transform(coefficients, this.transformed, horizontal, vertical, flipColumns);
            this.addColumns4(this.transformed, 4, pixels, flipRows ? (offset + (3 * stride)) : offset, flipRows ? -stride : stride, 4);
            return;
        }
        // Only the first 32 columns can have coefficients
        int columnBits = Math.min(widthLog2, 5);
        int columnMask = (1 << columnBits) - 1;
        int rows = (lastIndex >> columnBits) + 1;
        // Both are powers of two that are high enough for all coefficients
        int horizontalInputs = powerAbove(usedBits & columnMask);
        int verticalInputs = powerAbove(rows - 1);
        if ((sum > limit) && (identity || (sum > shiftedLimit) || !this.areRowsBelowLimit(commands, position, count, widthLog2, heightLog2))) {
            Arrays.fill(coefficients, 0, ((rows + 7) >> 3) << (widthLog2 + 2), 0L);
            this.addClamping(commands, position, count, widthLog2, heightLog2, rowShift, horizontal, vertical, flipRows, flipColumns, pixels, offset, stride);
        } else if ((horizontalInputs == 1) && (horizontal == DCT) && (widthLog2 > 2)) {
            this.addEqualColumns(verticalInputs, widthLog2, heightLog2, rowShift, vertical, flipRows, pixels, offset, stride);
        } else {
            // The columns after the last coefficient stay empty with an identity transform
            int columns = (horizontal == IDENTITY) ? horizontalInputs : (1 << widthLog2);
            // The scan order of the 2D types goes from one diagonal to the next, so none of the coefficients is on a later one than the last coefficient
            int last = commands[position + count - 1] >>> BlockCommands.COEFFICIENT_POSITION_SHIFT;
            int diagonals = identity ? NO_DIAGONALS : ((last >> columnBits) + (last & columnMask) + 1);
            this.transformRows(rows, verticalInputs, widthLog2, heightLog2, rowShift, horizontal, horizontalInputs, columns, flipColumns, diagonals);
            this.transformColumns(rows, verticalInputs, widthLog2, heightLog2, vertical, columns, flipRows, pixels, offset, stride);
        }
    }

    /** The lowest power of two that is higher than the value. */
    private static int powerAbove(int value) {
        return (value == 0) ? 1 : (Integer.highestOneBit(value) << 1);
    }

    /**
     * The row transforms only add up the coefficients of one row. So blocks above {@link #rowLimit} still can't overflow if every row is below it, and the sum of all rows is below {@link #columnLimit}
     * after the row shift.
     */
    private boolean areRowsBelowLimit(int[] commands, int position, int count, int widthLog2, int heightLog2) {
        int[] rowSums = this.rowSums;
        Arrays.fill(rowSums, 0);
        int rowShift = BlockCommands.COEFFICIENT_POSITION_SHIFT + Math.min(widthLog2, 5);
        int highest = 0;
        for (int n = position; n < (position + count); n++) {
            int row = commands[n] >>> rowShift;
            rowSums[row] += Math.abs(scaleInput(value(commands[n]), widthLog2, heightLog2));
            highest = Math.max(highest, rowSums[row]);
        }
        return highest <= this.rowLimit;
    }

    /**
     * Transforms blocks with such large coefficients that some values could need clamping.
     */
    private void addClamping(int[] commands, int position, int count, int widthLog2, int heightLog2, int rowShift, int horizontal, int vertical, boolean flipRows, boolean flipColumns, byte[] pixels, int offset, int stride) {
        int[] residual = this.clamping.transform(commands, position, count, widthLog2, heightLog2, rowShift, horizontal, vertical, this.rowMaximum, this.columnMaximum);
        int width = 1 << widthLog2;
        int height = 1 << heightLog2;
        for (int y = 0; y < height; y++) {
            int source = (flipRows ? (height - 1 - y) : y) * ClampingInverseTransform.STEP;
            for (int x = 0; x < width; x++) this.addToPixel(round(residual[source + (flipColumns ? (width - 1 - x) : x)], SHIFT), pixels, offset + (y * stride), x);
        }
    }

    /** How many inputs the transforms read. Their shortest versions have 4 inputs, or 8 for DCT64. */
    private static int readInputs(int inputs, int sizeLog2) {
        return Math.max(inputs, (sizeLog2 == 6) ? 8 : 4);
    }

    private static void transform(int kind, long[] in, int i, long[] out, int pairs, int sizeLog2, int inputs) {
        if (kind == DCT) {
            InverseDct.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        } else if (kind == ADST) {
            InverseAdst.transform(in, i, out, 0, pairs, sizeLog2, inputs);
        } else {
            int scale = IDENTITY_SCALE[sizeLog2];
            for (int n = 0; n < (4 << sizeLog2); n += 4) {
                for (int pair = 0; pair < pairs; pair++) out[n + pair] = (n < (4 * inputs)) ? Lanes.round(in[i + n + pair] * scale) : 0L;
            }
        }
    }

    /**
     * Only the first column has coefficients, so all columns of the result are the same. Blocks with a width of 4 are too small to win something with this.
     */
    private void addEqualColumns(int inputs, int widthLog2, int heightLog2, int rowShift, int kind, boolean flip, byte[] pixels, int offset, int stride) {
        long[] coefficients = this.coefficients;
        long[] intermediate = this.intermediate;
        int[] rowPositions = Lanes.INPUT_POSITIONS[heightLog2];
        int rowRound = (1 << rowShift) >> 1;
        for (int row = 0; row < readInputs(inputs, heightLog2); row += 2) {
            int index = ((row >> 3) << (widthLog2 + 2)) + ((row >> 1) & 3);
            long values = Lanes.round(coefficients[index] * 2896);
            coefficients[index] = 0L;
            int first = (int) values;
            int second = (int) ((values - first) >> 32);
            intermediate[rowPositions[row]] = (first + rowRound) >> rowShift;
            intermediate[rowPositions[row + 1]] = (second + rowRound) >> rowShift;
        }
        transform(kind, intermediate, 0, this.transformed, 1, heightLog2, inputs);
        int height = 1 << heightLog2;
        for (int y = 0; y < height; y++) {
            int value = round((int) this.transformed[(flip ? (height - 1 - y) : y) * 4], SHIFT);
            this.addToRow(value, pixels, offset + (y * stride), 1 << widthLog2);
        }
    }

    /**
     * Transforms the rows and stores the results as input of the column transforms.
     *
     * @param diagonals The sum of the row and the column of a coefficient is always lower than this.
     */
    private void transformRows(int rows, int verticalInputs, int widthLog2, int heightLog2, int rowShift, int kind, int inputs, int columns, boolean flip, int diagonals) {
        int[] rowPositions = Lanes.INPUT_POSITIONS[heightLog2];
        for (int group = 0; group < rows; group += 8) {
            int pairs = Math.min((rows - group + 1) >> 1, 4);
            // The coefficients of lower rows end earlier
            int groupInputs = Math.min(inputs, powerAbove(Math.max(0, diagonals - 1 - group)));
            int first = (group >> 3) << (widthLog2 + 2);
            transform(kind, this.coefficients, first, this.transformed, pairs, widthLog2, groupInputs);
            this.clearCoefficients(first, widthLog2, groupInputs);
            if (flip) reverse(this.transformed, pairs, 1 << widthLog2);
            for (int pair = 0; pair < pairs; pair++) {
                int row = group + (2 * pair);
                if (widthLog2 == 2) {
                    this.storeRows4(pair, rowPositions[row], rowPositions[row + 1], rowShift);
                } else {
                    this.storeRows(pair, rowPositions[row], rowPositions[row + 1], heightLog2, columns, rowShift);
                }
            }
        }
        long[] intermediate = this.intermediate;
        for (int row = (rows + 1) & ~1, end = readInputs(verticalInputs, heightLog2); row < end; row++) {
            for (int column = 0, index = rowPositions[row]; column < columns; column += 8, index += 4 << heightLog2) {
                intermediate[index] = 0L;
                intermediate[index + 1] = 0L;
                intermediate[index + 2] = 0L;
                intermediate[index + 3] = 0L;
            }
        }
    }

    /** Reverses the order of the outputs of a 1D transform, for the FLIPADST types. */
    private static void reverse(long[] transformed, int pairs, int size) {
        for (int pair = 0; pair < pairs; pair++) {
            for (int first = pair, last = pair + ((size - 1) * 4); first < last; first += 4, last -= 4) {
                long value = transformed[first];
                transformed[first] = transformed[last];
                transformed[last] = value;
            }
        }
    }

    /** Clears the first columns of a group of 8 rows. */
    private void clearCoefficients(int first, int widthLog2, int columns) {
        long[] coefficients = this.coefficients;
        int[] columnPositions = Lanes.INPUT_POSITIONS[widthLog2];
        for (int column = 0; column < columns; column++) {
            int index = first + columnPositions[column];
            coefficients[index] = 0L;
            coefficients[index + 1] = 0L;
            coefficients[index + 2] = 0L;
            coefficients[index + 3] = 0L;
        }
    }

    /**
     * Rounds two transformed rows and stores them as input of the column transforms, which need two columns in every long instead of two rows.
     *
     * @param target0 Where the first row belongs in the first 8 columns of {@link #intermediate}.
     * @param target1 The same for the second row.
     */
    private void storeRows(int pair, int target0, int target1, int heightLog2, int columns, int rowShift) {
        long[] transformed = this.transformed;
        long[] intermediate = this.intermediate;
        long round = Lanes.BIAS + (((1 << rowShift) >> 1) * Lanes.ONE);
        long mask = (LOW >>> rowShift) * Lanes.ONE;
        long bias = Lanes.BIAS >>> rowShift;
        int targetStep = 4 << heightLog2;
        // The first longs of the four columns that are on the left side of a pair: 0, 1, 2 and 3, or 0, 1, 4 and 5. The other sides are this distance behind them.
        int distance = this.pairDistance * 4;
        int third = 24 - distance;
        for (int source = pair, end = pair + (4 * columns); source < end; source += 32, target0 += targetStep, target1 += targetStep) {
            long left = transformed[source] + round;
            long right = transformed[source + distance] + round;
            intermediate[target0] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + 4] + round;
            right = transformed[source + distance + 4] + round;
            intermediate[target0 + 1] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 1] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + third] + round;
            right = transformed[source + 24] + round;
            intermediate[target0 + 2] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 2] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
            left = transformed[source + third + 4] + round;
            right = transformed[source + 28] + round;
            intermediate[target0 + 3] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + 3] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
        }
    }

    /** The same as {@link #storeRows} for blocks with a width of 4. */
    private void storeRows4(int pair, int target0, int target1, int rowShift) {
        long[] transformed = this.transformed;
        long[] intermediate = this.intermediate;
        long round = Lanes.BIAS + (((1 << rowShift) >> 1) * Lanes.ONE);
        long mask = (LOW >>> rowShift) * Lanes.ONE;
        long bias = Lanes.BIAS >>> rowShift;
        for (int n = 0, source = pair; n < 2; n++, source += 4) {
            long left = transformed[source] + round;
            long right = transformed[source + 8] + round;
            intermediate[target0 + n] = ((((left & LOW) | (right << 32)) >>> rowShift) & mask) - bias;
            intermediate[target1 + n] = ((((left >>> 32) | (right & ~LOW)) >>> rowShift) & mask) - bias;
        }
    }

    private void transformColumns(int rows, int inputs, int widthLog2, int heightLog2, int kind, int columns, boolean flip, byte[] pixels, int offset, int stride) {
        long[] transformed = this.transformed;
        // The rows after the last coefficient stay empty with an identity transform. The residual gets added in steps of 4 rows.
        int height = (kind == IDENTITY) ? ((rows + 3) & ~3) : (1 << heightLog2);
        // With only one input, all rows of the result are the same, so a single one is enough
        boolean equalRows = (inputs == 1) && (kind == DCT);
        int transformLog2 = equalRows ? 0 : heightLog2;
        if (flip) {
            // Starts with the last row and goes up
            offset += (height - 1) * stride;
            stride = -stride;
        }
        if (widthLog2 == 2) {
            transform(kind, this.intermediate, 0, transformed, 2, transformLog2, inputs);
            this.addColumns4(transformed, equalRows ? 0 : 4, pixels, offset, stride, height);
            return;
        }
        for (int column = 0; column < columns; column += 8) {
            transform(kind, this.intermediate, column << (heightLog2 - 1), transformed, 4, transformLog2, inputs);
            if (equalRows) {
                this.addEqualRows(transformed, column, pixels, offset, stride, height);
            } else {
                this.addColumns(transformed, column, pixels, offset, stride, height);
            }
        }
    }

}
