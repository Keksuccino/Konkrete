package de.keksuccino.persephone.media.video.av1.entropy;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reader has copies of the code of {@link RangeDecoder}, calculates contexts before it needs them, and reads many signs at once. So it gets compared with a slow version that does one step
 * after the other, like the coeffs syntax in section 5.11.39 of the specification.
 */
class CoefficientReaderTest {

    /** Sig_Ref_Diff_Offset: row and column of the neighbors for coeff_base. The first three are Mag_Ref_Offset_With_Tx_Class, the ones for coeff_br. */
    private static final int[][] NEIGHBORS = {{0, 1, 1, 0, 1, 1, 0, 2, 2, 0}, {0, 1, 1, 0, 0, 2, 0, 3, 0, 4}, {1, 0, 0, 1, 2, 0, 3, 0, 4, 0}};

    /** The number of coefficients that {@link #readSlowly} wrote. */
    private int count;
    /** Large levels with a Golomb code, and coefficients that get limited. The test is worth nothing if the data doesn't have them. */
    private int golombCodes;
    private int limited;

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void readsTheSameAsTheSpecification(int bitDepth) {
        for (int baseQIndex : new int[] {0, 100, 255}) {
            this.compare(bitDepth, baseQIndex, true, null);
        }
        byte[] matrix = new byte[1024];
        new SplittableRandom(2).nextBytes(matrix);
        this.compare(bitDepth, 50, true, matrix);
        this.compare(bitDepth, 50, false, null);
        assertTrue(this.golombCodes > 1000, () -> this.golombCodes + " Golomb codes");
        assertTrue(this.limited > 100, () -> this.limited + " limited coefficients");
    }

    /** The quotient only changes at multiples of the divisor, so it's right everywhere if it's right there and directly below. */
    @Test
    void dividesExactly() {
        for (int divisor = (128 * 32) + 1; divisor <= (255 * 32) + 1; divisor += 32) {
            // 15 signs, SymbolValue is always below SymbolRange = 8 * divisor
            long limit = ((long) divisor << 15) - 1L;
            for (int quotient = 1; quotient < (1 << 15); quotient++) {
                long multiple = (long) divisor * quotient;
                if ((CoefficientReader.divide(multiple, divisor) != quotient) || (CoefficientReader.divide(multiple - 1L, divisor) != (quotient - 1))) assertEquals(quotient, CoefficientReader.divide(multiple, divisor), "multiple of " + divisor);
            }
            assertEquals((1 << 15) - 1, CoefficientReader.divide(limit, divisor));
        }
    }

    /**
     * Reads blocks with all transform sizes and types from the same data in both ways.
     */
    private void compare(int bitDepth, int baseQIndex, boolean adapt, byte[] matrix) {
        SplittableRandom random = new SplittableRandom((bitDepth * 1000L) + baseQIndex);
        byte[] data = createData(random);
        CdfContext expectedCdfs = new CdfContext();
        CdfContext actualCdfs = new CdfContext();
        expectedCdfs.setDefaults(baseQIndex);
        actualCdfs.setDefaults(baseQIndex);
        RangeDecoder expectedDecoder = new RangeDecoder();
        RangeDecoder actualDecoder = new RangeDecoder();
        expectedDecoder.start(data, 0, data.length, expectedCdfs, adapt);
        actualDecoder.start(data, 0, data.length, actualCdfs, adapt);
        CoefficientReader reader = new CoefficientReader();
        reader.startTile(bitDepth);
        int[] expected = new int[1024];
        int[] actual = new int[1024];
        for (int block = 0; block < 1500; block++) {
            int txSize = random.nextInt(Av1Constants.TX_SIZES_ALL);
            boolean small = Math.max(Av1Tables.TX_WIDTH[txSize], Av1Tables.TX_HEIGHT[txSize]) <= 16;
            int txType = small ? random.nextInt(16) : Av1Constants.DCT_DCT;
            int sizeContext = (Av1Tables.TX_SIZE_SQR[txSize] + Av1Tables.TX_SIZE_SQR_UP[txSize] + 1) >> 1;
            int planeType = random.nextInt(2);
            int signContext = random.nextInt(3);
            // The largest quantizers of 12-bit video have 15 bits
            int dcQuantizer = 4 + random.nextInt(1 << (bitDepth + 2));
            int acQuantizer = 4 + random.nextInt(1 << (bitDepth + 3));
            int endOfBlock = reader.readEndOfBlock(expectedDecoder, planeType, txSize, sizeContext, txType);
            assertEquals(endOfBlock, reader.readEndOfBlock(actualDecoder, planeType, txSize, sizeContext, txType));

            Arrays.fill(expected, 0);
            Arrays.fill(actual, 0);
            int expectedContext = this.readSlowly(expectedDecoder, planeType, txSize, sizeContext, txType, endOfBlock, signContext, dcQuantizer, acQuantizer, matrix, (1 << (bitDepth + 7)) - 1, expected);
            assertEquals(expectedContext, reader.read(actualDecoder, planeType, txSize, sizeContext, txType, endOfBlock, signContext, dcQuantizer, acQuantizer, matrix, 0, actual, 0));
            assertEquals(this.count, reader.getCount());
            assertArrayEquals(expected, actual);
            assertEquals(expectedDecoder.window, actualDecoder.window);
            assertEquals(expectedDecoder.range, actualDecoder.range);
            assertEquals(expectedDecoder.position, actualDecoder.position);
        }
        assertArrayEquals(expectedCdfs.values, actualCdfs.values);
    }

    /**
     * Any data is a valid sequence of symbols. Zeros lead to the first symbol of every CDF, and ones to the last one, so runs of them make many large levels.
     */
    private static byte[] createData(SplittableRandom random) {
        byte[] data = new byte[60000];
        random.nextBytes(data);
        for (int i = 0; i < data.length; i += 1 + random.nextInt(60)) {
            Arrays.fill(data, i, Math.min(data.length, i + random.nextInt(8)), (byte) (random.nextBoolean() ? 0xFF : 0));
        }
        return data;
    }

    private int readSlowly(RangeDecoder decoder, int planeType, int txSize, int sizeContext, int txType, int endOfBlock, int signContext, int dcQuantizer, int acQuantizer, byte[] matrix, int maxValue, int[] output) {
        int txClass = (txType < Av1Constants.V_DCT) ? ScanTables.CLASS_2D : ((txType & 1) == 0) ? ScanTables.CLASS_VERTICAL : ScanTables.CLASS_HORIZONTAL;
        int[] scan = ScanTables.get(txSize, txClass);
        int columns = Math.min(Av1Tables.TX_WIDTH[txSize], 32);
        // With space for the neighbors behind the edges, which are always 0
        int[][] levels = new int[32 + 5][32 + 5];
        int tableContext = (sizeContext * 2) + planeType;
        int rangeTable = Cdfs.COEFF_BR + (((Math.min(sizeContext, 3) * 2) + planeType) * 21 * Cdfs.COEFF_BR_SIZE);
        for (int c = endOfBlock - 1; c >= 0; c--) {
            int position = (scan[c] >> ScanTables.POSITION_SHIFT) & ScanTables.POSITION_MASK;
            int row = position / columns;
            int column = position % columns;
            int level;
            if (c == (endOfBlock - 1)) {
                int context = (c == 0) ? 0 : (c <= (scan.length / 8)) ? 1 : (c <= (scan.length / 4)) ? 2 : 3;
                level = decoder.symbol(Cdfs.COEFF_BASE_EOB + (((tableContext * 4) + context) * Cdfs.COEFF_BASE_EOB_SIZE), 3) + 1;
            } else {
                int context = 0;
                if ((c > 0) || (txClass != ScanTables.CLASS_2D)) context = (scan[c] >>> ScanTables.BASE_OFFSET_SHIFT) + Math.min((sumOfNeighbors(levels, row, column, txClass, 5, 3) + 1) >> 1, 4);
                level = decoder.symbol(Cdfs.COEFF_BASE + (((tableContext * 42) + context) * Cdfs.COEFF_BASE_SIZE), 4);
            }
            if (level == 3) {
                boolean close = switch (txClass) {
                    case ScanTables.CLASS_2D -> (row < 2) && (column < 2);
                    case ScanTables.CLASS_HORIZONTAL -> column == 0;
                    default -> row == 0;
                };
                int context = Math.min((sumOfNeighbors(levels, row, column, txClass, 3, 15) + 1) >> 1, 6) + ((c == 0) ? 0 : close ? 7 : 14);
                for (int i = 0; i < 4; i++) {
                    int symbol = decoder.symbol(rangeTable + (context * Cdfs.COEFF_BR_SIZE), 4);
                    level += symbol;
                    if (symbol < 3) break;
                }
            }
            levels[row][column] = level;
        }

        int pixels = Av1Tables.TX_WIDTH[txSize] * Av1Tables.TX_HEIGHT[txSize];
        int denominator = (pixels > 1024) ? 4 : (pixels > 256) ? 2 : 1;
        long levelSum = 0L;
        int category = 0;
        this.count = 0;
        for (int c = 0; c < endOfBlock; c++) {
            int position = (scan[c] >> ScanTables.POSITION_SHIFT) & ScanTables.POSITION_MASK;
            long level = levels[position / columns][position % columns];
            if (level == 0L) continue;
            boolean negative = (c == 0) ? decoder.bool(Cdfs.DC_SIGN + (((planeType * 3) + signContext) * Cdfs.DC_SIGN_SIZE)) : (decoder.bit() == 1);
            if (level == 15L) {
                level += readGolomb(decoder);
                this.golombCodes++;
            }
            level &= 0xFFFFF;
            if (c == 0) category = negative ? 1 : 2;
            levelSum += level;
            long quantizer = (c == 0) ? dcQuantizer : acQuantizer;
            if (matrix != null) quantizer = ((quantizer * (matrix[position] & 0xFF)) + 16) >> 5;
            long value = ((level * quantizer) & 0xFFFFFF) / denominator;
            long limit = negative ? (maxValue + 1L) : maxValue;
            if (value > limit) this.limited++;
            value = Math.min(value, limit);
            output[this.count++] = (position << BlockCommands.COEFFICIENT_POSITION_SHIFT) | ((int) (negative ? -value : value) & BlockCommands.COEFFICIENT_VALUE_MASK);
        }
        return (int) Math.min(levelSum, 63L) | (category << 6);
    }

    private static int sumOfNeighbors(int[][] levels, int row, int column, int txClass, int count, int limit) {
        int sum = 0;
        for (int i = 0; i < count; i++) {
            sum += Math.min(levels[row + NEIGHBORS[txClass][i * 2]][column + NEIGHBORS[txClass][(i * 2) + 1]], limit);
        }
        return sum;
    }

    /** read_golomb, with the limit of 20 length bits. */
    private static int readGolomb(RangeDecoder decoder) {
        int length = 0;
        while (decoder.bit() == 0) {
            if (++length == 20) {
                length = 19;
                break;
            }
        }
        return (1 << length) + decoder.literal(length) - 1;
    }

}
