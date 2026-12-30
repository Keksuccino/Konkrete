package de.keksuccino.persephone.media.video.vp9.entropy;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import de.keksuccino.persephone.media.video.vpx.BoolEncoder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CoefficientReaderTest {

    /** Used for more_coefs, and for the decisions if a coefficient is larger than 0 and larger than 1. */
    private static final int PROBABILITY = 129;
    /** The probabilities that the largest token has in its tree if the last one of the others is {@link #PROBABILITY} (pareto_table[ 64 ] of the specification). */
    private static final int[] LARGEST_TOKEN = {214, 239, 255, 253};
    /** cat6_prob, with the probabilities of high_bit in front of it. */
    private static final int[] EXTRA_BITS = {255, 255, 255, 255, 254, 254, 254, 252, 249, 243, 230, 196, 177, 153, 140, 133, 130, 129};
    /** The smallest value of the largest token. */
    private static final int FIRST_VALUE = 67;
    /** All probabilities of the tokens above ONE_TOKEN if the last one of the others is {@link #PROBABILITY} (pareto_table[ 64 ]). */
    private static final int[] LARGE_TOKENS = {214, 146, 171, 239, 174, 255, 237, 253};
    /** cat1_prob to cat5_prob, and the smallest values of these tokens. */
    private static final int[][] CATEGORIES = {{159}, {165, 145}, {173, 148, 140}, {176, 155, 140, 135}, {180, 157, 141, 134, 130}};
    private static final int[] CATEGORY_VALUES = {5, 7, 11, 19, 35};

    /**
     * The largest token has more bits if the pixels have more. If the reader gets their number wrong, everything behind the coefficient is garbage.
     *
     * @param extraBits What gets added to {@link #FIRST_VALUE}.
     */
    @ParameterizedTest
    @CsvSource({"8, 14, 16383, 1", "8, 14, 10922, 3", "10, 16, 65535, 1", "10, 16, 32768, 2", "10, 16, 0, 4", "12, 18, 262143, 1", "12, 18, 131073, 3"})
    void largestTokenDependsOnTheBitDepth(int bitDepth, int extraBitCount, int extraBits, int quantizer) {
        for (boolean negative : new boolean[]{false, true}) {
            BoolEncoder encoder = new BoolEncoder();
            for (int i = 0; i < 3; i++) encoder.write(true, PROBABILITY);
            for (int probability : LARGEST_TOKEN) encoder.write(true, probability);
            for (int i = extraBitCount - 1; i >= 0; i--) encoder.write(((extraBits >> i) & 1) != 0, EXTRA_BITS[EXTRA_BITS.length - 1 - i]);
            encoder.writeBit(negative);
            // No more_coefs, and then something behind the block
            encoder.write(false, PROBABILITY);
            encoder.writeLiteral(0b1011001, 7);
            byte[] data = encoder.finish();
            BoolDecoder decoder = new BoolDecoder();
            decoder.start(data, 0, data.length);

            int[] output = new int[16];
            CoefficientReader reader = createReader(bitDepth);
            assertEquals(1, reader.read(decoder, Vp9Constants.TX_4X4, Vp9Constants.DCT_DCT, 0, 0, 0, quantizer, 1, output, 0));
            assertEquals(1, reader.getEndOfBlock());
            int value = (FIRST_VALUE + extraBits) * quantizer;
            assertEquals((negative ? -value : value) & BlockCommands.COEFFICIENT_VALUE_MASK, output[0]);
            assertEquals(0b1011001, decoder.literal(7));
        }
    }

    /**
     * The reader has its own copies of the code of {@link BoolDecoder}, and finds contexts with packed tables. So it gets compared with a slow version of the tokens syntax in section 6.4.24 of the
     * specification that does neither. Every context has other probabilities, so a wrong one leads to other coefficients soon.
     */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void readsTheSameAsTheSpecification(int bitDepth) {
        SplittableRandom random = new SplittableRandom(bitDepth);
        FrameProbabilities probabilities = new FrameProbabilities();
        for (int i = 0; i < Probabilities.COEFFICIENT_CONTEXTS; i++) {
            int index = Probabilities.COEFFICIENTS + (i * 3);
            // Most blocks shouldn't end after a few tokens
            probabilities.values[index] = (byte) (1 + random.nextInt(40));
            probabilities.values[index + 1] = (byte) (1 + random.nextInt(255));
            probabilities.values[index + 2] = (byte) PROBABILITY;
        }
        // Any data is a valid sequence of tokens
        byte[] data = new byte[1000000];
        random.nextBytes(data);
        // BoolValue has to be smaller than BoolRange, which is 255 at the start
        data[0] = 0;
        BoolDecoder expectedDecoder = new BoolDecoder();
        BoolDecoder actualDecoder = new BoolDecoder();
        expectedDecoder.start(data, 0, data.length);
        actualDecoder.start(data, 0, data.length);
        SymbolCounts counts = new SymbolCounts();
        counts.clear();
        int[] expectedCounts = counts.coefficients.clone();
        CoefficientReader reader = new CoefficientReader();
        reader.startTile(probabilities, counts, bitDepth);
        for (int block = 0; block < 8000; block++) {
            int txSize = random.nextInt(4);
            int txType = random.nextInt(4);
            int planeType = random.nextInt(2);
            int refType = random.nextInt(2);
            int context = random.nextInt(3);
            int dcQuantizer = 4 + random.nextInt(1000);
            int acQuantizer = 4 + random.nextInt(1000);
            int[] expected = new int[1025];
            int[] actual = new int[1025];
            int firstContext = ((((txSize * 2) + planeType) * 2) + refType) * Probabilities.CONTEXTS_PER_TABLE;
            int endOfBlock = readSlowly(expectedDecoder, probabilities.values, expectedCounts, bitDepth, txSize, txType, firstContext, context, dcQuantizer, acQuantizer, expected);
            // The last entry is the number of coefficients
            actual[1024] = reader.read(actualDecoder, txSize, txType, planeType, refType, context, dcQuantizer, acQuantizer, actual, 0);
            assertArrayEquals(expected, actual);
            assertEquals(endOfBlock, reader.getEndOfBlock());
        }
        assertEquals(expectedDecoder.literal(20), actualDecoder.literal(20));
        for (int i = 0; i < expectedCounts.length; i++) {
            if ((i & 7) != SymbolCounts.PROBABILITIES) assertEquals(expectedCounts[i], counts.coefficients[i]);
        }
    }

    private static int readSlowly(BoolDecoder decoder, byte[] probabilities, int[] counts, int bitDepth, int txSize, int txType, int firstContext, int context, int dcQuantizer, int acQuantizer, int[] output) {
        long[] scan = ScanTables.get(txSize, txType);
        int[] energies = new int[1024];
        boolean checked = true;
        int size = 16 << (2 * txSize);
        for (int i = 0; i < size; i++) {
            int position = (int) scan[i] & ScanTables.POSITION_MASK;
            if (i > 0) {
                int neighbor1 = (int) (scan[i] >> ScanTables.NEIGHBOR_1_SHIFT) & ScanTables.POSITION_MASK;
                int neighbor2 = (int) (scan[i] >> ScanTables.NEIGHBOR_2_SHIFT) & ScanTables.POSITION_MASK;
                context = (int) (scan[i] >>> (ScanTables.BAND_SHIFT + SymbolCounts.COEFFICIENT_SHIFT)) + ((1 + energies[neighbor1] + energies[neighbor2]) >> 1);
            }
            int probability = Probabilities.COEFFICIENTS + ((firstContext + context) * 3);
            int count = ((firstContext + context) << SymbolCounts.COEFFICIENT_SHIFT) + (checked ? SymbolCounts.CHECKED : 0);
            if (checked && !decoder.flag(probabilities[probability] & 0xFF)) {
                counts[count + SymbolCounts.NO_MORE_COEFS]++;
                return i;
            }
            checked = false;
            if (!decoder.flag(probabilities[probability + 1] & 0xFF)) {
                counts[count + SymbolCounts.ZERO_TOKEN]++;
                continue;
            }
            checked = true;
            int value = 1;
            energies[position] = 1;
            if (!decoder.flag(PROBABILITY)) {
                counts[count + SymbolCounts.ONE_TOKEN]++;
            } else {
                counts[count + SymbolCounts.TWO_TOKEN]++;
                value = readLargeToken(decoder, bitDepth);
                energies[position] = (value == 2) ? 2 : (value <= 4) ? 3 : (value <= 10) ? 4 : 5;
            }
            value = (value * ((i == 0) ? dcQuantizer : acQuantizer)) / ((txSize == Vp9Constants.TX_32X32) ? 2 : 1);
            if (decoder.flag()) value = -value;
            output[output[1024]++] = (position << BlockCommands.COEFFICIENT_POSITION_SHIFT) | (value & BlockCommands.COEFFICIENT_VALUE_MASK);
        }
        return size;
    }

    private static int readLargeToken(BoolDecoder decoder, int bitDepth) {
        if (!decoder.flag(LARGE_TOKENS[0])) {
            if (!decoder.flag(LARGE_TOKENS[1])) return 2;
            return decoder.flag(LARGE_TOKENS[2]) ? 4 : 3;
        }
        int category;
        if (!decoder.flag(LARGE_TOKENS[3])) {
            category = decoder.flag(LARGE_TOKENS[4]) ? 1 : 0;
        } else if (!decoder.flag(LARGE_TOKENS[5])) {
            category = decoder.flag(LARGE_TOKENS[6]) ? 3 : 2;
        } else {
            category = decoder.flag(LARGE_TOKENS[7]) ? 5 : 4;
        }
        boolean largest = category == 5;
        int[] bits = largest ? Arrays.copyOfRange(EXTRA_BITS, 12 - bitDepth, EXTRA_BITS.length) : CATEGORIES[category];
        int extraBits = 0;
        for (int probability : bits) {
            extraBits = (extraBits << 1) | decoder.bit(probability);
        }
        return (largest ? FIRST_VALUE : CATEGORY_VALUES[category]) + extraBits;
    }

    private static CoefficientReader createReader(int bitDepth) {
        FrameProbabilities probabilities = new FrameProbabilities();
        Arrays.fill(probabilities.values, (byte) PROBABILITY);
        SymbolCounts counts = new SymbolCounts();
        counts.clear();
        CoefficientReader reader = new CoefficientReader();
        reader.startTile(probabilities, counts, bitDepth);
        return reader;
    }

}
