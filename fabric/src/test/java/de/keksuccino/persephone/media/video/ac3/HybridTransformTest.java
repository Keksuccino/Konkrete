package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HybridTransformTest {

    private static final int BLOCKS = 6;
    /** Half of the smallest step that the constants of the specification have. */
    private static final double TOLERANCE = 1.6E-5D;

    @Test
    void undoingMatchesTheFormulaOfTheSpecification() {
        Random random = new Random(5L);
        float[][] values = new float[BLOCKS][20];
        for (float[] value : values) {
            for (int bin = 0; bin < 20; bin++) value[bin] = random.nextFloat() - 0.5F;
        }
        double[][] expected = new double[BLOCKS][20];
        for (int block = 0; block < BLOCKS; block++) {
            for (int bin = 0; bin < 20; bin++) {
                double sum = values[0][bin] / Math.sqrt(2.0D);
                for (int i = 1; i < BLOCKS; i++) sum += values[i][bin] * Math.cos((i * ((2 * block) + 1) * Math.PI) / 12.0D);
                expected[block][bin] = ((bin >= 3) && (bin < 17)) ? (Math.sqrt(2.0D) * sum) : values[block][bin];
            }
        }
        HybridTransform.undo(values, 3, 17);
        for (int block = 0; block < BLOCKS; block++) {
            for (int bin = 0; bin < 20; bin++) assertEquals(expected[block][bin], values[block][bin], 1.0E-6D);
        }
    }

    /** The first or last vector of some quantizers, from section E.3 of the specification. */
    @ParameterizedTest
    @CsvSource({ "1,0,2,1bff,1283,0452,10ad,28ac,12d4", "2,7,3,0ea9,fbd6,10bb,f365,3e38,27ca", "4,0,5,5903,15c0,e9e6,ff64,fe06,ffdf", "4,31,5,1e6c,05b6,47db,3bc0,c26d,fb95" })
    void smallQuantizersHaveVectors(int quantizer, int vector, int bits, String value0, String value1, String value2, String value3, String value4, String value5) {
        String[] values = { value0, value1, value2, value3, value4, value5 };
        float[][] output = read(new BitWriter().write(0, 2).write(vector, bits).write(vector, bits), 3, quantizer, quantizer);
        for (int i = 0; i < BLOCKS; i++) {
            double expected = (short) Integer.parseInt(values[i], 16) / (32768.0D * 8.0D);
            assertEquals(expected, output[i][0], 1.0E-7D);
            assertEquals(expected, output[i][1], 1.0E-7D);
        }
    }

    /**
     * Rows of table E.2.6: the bits without a gain, and for a gain of 2 and of 4 the constants a and b for large values. b is different for positive and negative numbers.
     */
    @ParameterizedTest
    @CsvSource({ "8,3,d555,4000,eaab,edb7,2000,fb6e", "9,4,c925,4000,d249,e666,2000,eccd", "12,7,c104,4000,c208,e0c2,2000,e183", "16,11,c010,4000,c020,e00c,2000,e018" })
    void gainsMatchTheSpecification(int quantizer, int bits, String a2, String positive2, String negative2, String a4, String positive4, String negative4) {
        checkGain(quantizer, bits, 1, bits - 1, a2, positive2, negative2);
        checkGain(quantizer, bits, 2, bits, a4, positive4, negative4);
    }

    /**
     * @param gain As power of 2.
     */
    private static void checkGain(int quantizer, int bits, int gain, int largeBits, String a, String positive, String negative) {
        int smallBits = bits - gain;
        int maxLarge = (1 << (largeBits - 1)) - 1;
        int[] large = { 0, maxLarge, -1, -maxLarge - 1 };
        BitWriter writer = new BitWriter().write(3, 2).write(9 * gain, 5);
        // The lowest possible number tells that a large value follows
        for (int value : large) writer.write(1 << (smallBits - 1), smallBits).write(value, largeBits);
        writer.write(0, smallBits).write((1 << (smallBits - 1)) - 1, smallBits);
        float[][] output = read(writer, 0, quantizer);
        for (int i = 0; i < large.length; i++) {
            double x = Math.scalb((double) large[i], 1 - largeBits);
            assertEquals(x + (x * toFraction(a)) + toFraction((large[i] >= 0) ? positive : negative), output[i][0], 2.0D * TOLERANCE);
        }
        assertEquals(0.0F, output[4][0]);
        assertEquals(Math.scalb((double) ((1 << (smallBits - 1)) - 1), 1 - bits), output[5][0], TOLERANCE);
    }

    private static double toFraction(String hex) {
        return (short) Integer.parseInt(hex, 16) / 32768.0D;
    }

    /** With 1 bit per gain, only the quantizers 8 to 11 or 8 to 16 have one. All others go from -1 to 1 without it. */
    @Test
    void everyModeHasGainsForOtherQuantizers() {
        float[][] output = read(new BitWriter().write(1, 2).write(1, 1).write(0b010101010101, 12).write(0x3F, 7).write(0, 7).write(0, 7).write(0, 7).write(0, 7).write(-0x3F, 7), 0, 8, 12);
        assertEquals(0.25F, output[0][0]);
        assertEquals((2.0D * 63.0D) / 127.0D, output[0][1], TOLERANCE);
        assertEquals((-2.0D * 63.0D) / 127.0D, output[5][1], TOLERANCE);
        output = read(new BitWriter().write(2, 2).write(0b01, 2).write(0b001001001001, 12).write(0b001001, 6).write(1, 5).write(0, 5).write(0, 5).write(0, 5).write(0, 5).write(-1, 5), 0, 8, 12);
        assertEquals(2.0D / 7.0D, output[0][0], TOLERANCE);
        assertEquals(1.0D / 64.0D, output[0][1], TOLERANCE);
        assertEquals(-1.0D / 64.0D, output[5][1], TOLERANCE);
        // Without gains
        output = read(new BitWriter().write(0, 2).write(0b001001001001, 12).write(0b001111, 6), 0, 8);
        assertEquals(2.0D / 7.0D, output[4][0], TOLERANCE);
        assertEquals(-2.0D / 7.0D, output[5][0], TOLERANCE);
    }

    @Test
    void impossibleGroupsOfGainsAreBroken() {
        CodedChannel channel = createChannel(0, 8);
        assertTrue(new HybridTransform().read(createReader(new BitWriter().write(3, 2).write(26, 5)), channel, new float[BLOCKS][CodedChannel.MAX_BINS]));
        assertFalse(new HybridTransform().read(createReader(new BitWriter().write(3, 2).write(27, 5)), channel, new float[BLOCKS][CodedChannel.MAX_BINS]));
    }

    private static float[][] read(BitWriter bits, int exponent, int... quantizers) {
        float[][] output = new float[BLOCKS][CodedChannel.MAX_BINS];
        assertTrue(new HybridTransform().read(createReader(bits), createChannel(exponent, quantizers), output));
        return output;
    }

    private static CodedChannel createChannel(int exponent, int... quantizers) {
        CodedChannel channel = new CodedChannel();
        channel.end = quantizers.length;
        for (int bin = 0; bin < quantizers.length; bin++) {
            channel.quantizers[bin] = (byte) quantizers[bin];
            channel.exponents[bin] = (byte) exponent;
        }
        return channel;
    }

    private static PacketBitReader createReader(BitWriter bits) {
        PacketBitReader reader = new PacketBitReader();
        byte[] data = bits.toBytes();
        reader.start(data, 0, data.length);
        return reader;
    }

}
