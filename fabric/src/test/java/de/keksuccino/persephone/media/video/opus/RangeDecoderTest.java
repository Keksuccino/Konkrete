package de.keksuccino.persephone.media.video.opus;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RangeDecoderTest {

    private static final short[] TABLE = { 200, 120, 60, 13, 1, 0 };
    /** The values of every round of {@link #valuesMatchReferenceDecoder()}, from libopus. The last rounds are behind the end of the frame. */
    private static final int[][] EXPECTED = {
            { 0, 0, 9, 66, -1632174264, 109, 414, 52, 0x09FC3200 },
            { 0, 0, 3, 48, 1629861448, 19, 819, 103, 0x00C76700 },
            { 0, 0, 5, 4, 733666305, 21, 1225, 154, 0x0F8E2000 },
            { 0, 0, 8, 8, 1481940705, 10, 1630, 204, 0x0136A200 },
            { 1, 1, 2, 14, 1265040256, 82, 2044, 256, 0x0B8A0200 },
            { 0, 1, 5, 49, -1538690405, 32, 2462, 308, 0x4CCFDF00 },
            { 1, 0, 4, 39, 1602870318, 119, 2864, 358, 0x088F5E00 }
    };

    @Test
    void valuesMatchReferenceDecoder() {
        byte[] data = new byte[60];
        // What's outside of the frame must not matter
        for (int i = 0; i < data.length; i++) data[i] = (byte) (((i - 10) * 73) + 41);
        RangeDecoder range = new RangeDecoder();
        range.start(data, 10, 40);
        assertEquals(40, range.getSize());
        assertEquals(1, range.getUsedBits());
        for (int[] expected : EXPECTED) {
            assertEquals(expected[0], range.readSymbol(TABLE, 0, 8));
            assertEquals(expected[1] != 0, range.readFlag(2));
            int symbol = range.readFrequency(1000) / 100;
            range.skip(symbol * 100, (symbol * 100) + 100, 1000);
            assertEquals(expected[2], symbol);
            assertEquals(expected[3], range.readUniform(77));
            // This number of values only fits into 32 bits without a sign
            assertEquals(expected[4], range.readUniform((int) 3_000_000_000L));
            assertEquals(expected[5], range.readRawBits(7));
            assertEquals(expected[6], range.getUsedBitFractions());
            assertEquals(expected[7], range.getUsedBits());
            assertEquals(expected[8], range.getFinalRange());
        }
    }

    /**
     * Compares the used bits with the procedure in RFC 6716, section 4.1.6.2, for many different ranges.
     */
    @Test
    void bitFractionsMatchSpecification() {
        byte[] data = new byte[1275];
        new Random(1L).nextBytes(data);
        RangeDecoder range = new RangeDecoder();
        for (int size = 1; size <= data.length; size++) {
            range.start(data, data.length - size, size);
            for (int i = 0; i < 100; i++) {
                range.readUniform(3 + i);
                int bits = 32 - Integer.numberOfLeadingZeros(range.getFinalRange());
                long mantissa = range.getFinalRange() >>> (bits - 16);
                int logarithm = bits;
                for (int round = 0; round < 3; round++) {
                    mantissa = (mantissa * mantissa) >> 15;
                    logarithm = (2 * logarithm) + (int) (mantissa >> 16);
                    mantissa >>= mantissa >> 16;
                }
                assertEquals(((range.getUsedBits() + bits) * 8) - logarithm, range.getUsedBitFractions());
            }
        }
    }

    @Test
    void removedEndIsNotReadAnymore() {
        byte[] data = new byte[20];
        data[9] = 0x5A;
        data[19] = -1;
        RangeDecoder range = new RangeDecoder();
        range.start(data, 0, data.length);
        range.removeEnd(10);
        assertEquals(10, range.getSize());
        assertEquals(0x5A, range.readRawBits(8));
        // Nothing is left behind the first byte, so everything else is zero
        for (int i = 0; i < 20; i++) assertEquals(0, range.readRawBits(25));
    }

}
