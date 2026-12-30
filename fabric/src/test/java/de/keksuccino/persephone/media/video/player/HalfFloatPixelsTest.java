package de.keksuccino.persephone.media.video.player;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HalfFloatPixelsTest {

    /**
     * The numbers have to be exact, otherwise the GPU would show other colors than the CPU.
     */
    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void everyPixelHasItsExactNumber(int bitDepth) {
        // The last three pixels don't fill a whole long
        int count = (1 << bitDepth) - 1;
        byte[] pixels = new byte[(2 * count) + 6];
        for (int i = 0; i < count; i++) {
            pixels[(2 * i) + 6] = (byte) i;
            pixels[(2 * i) + 7] = (byte) (i >> 8);
        }
        ByteBuffer target = ByteBuffer.allocate((2 * count) + 4).order(ByteOrder.LITTLE_ENDIAN);
        HalfFloatPixels.copyRow(bitDepth, pixels, 6, target, 2, count);
        for (int i = 0; i < count; i++) {
            assertEquals(HalfFloatPixels.getZero(bitDepth) + (i / HalfFloatPixels.SCALE), decode(target.getShort((2 * i) + 2)));
        }
        // Nothing around the row changes
        assertEquals(0, target.getShort(0));
        assertEquals(0, target.getShort((2 * count) + 2));
    }

    @Test
    void pairsOfPixelsGetTheSameNumbers() {
        int[] pairs = new int[2049];
        for (int i = 0; i < 2048; i++) pairs[i] = (2 * i) | (((2 * i) + 1) << 16);
        pairs[2048] = 5;
        HalfFloatPixels.convertPairs12Bit(pairs, 2048);
        for (int i = 0; i < 4096; i++) assertEquals(HalfFloatPixels.getZero(12) + (i / HalfFloatPixels.SCALE), decode((short) (pairs[i / 2] >> (16 * (i & 1)))));
        assertEquals(5, pairs[2048]);
        for (int i = 0; i < 1024; i++) {
            int pair = (i | ((1023 - i) << 16)) + HalfFloatPixels.PAIR_BIAS_10_BIT;
            assertEquals(1.0F + (i / HalfFloatPixels.SCALE), decode((short) pair));
            assertEquals(1.0F + ((1023 - i) / HalfFloatPixels.SCALE), decode((short) (pair >> 16)));
        }
    }

    /**
     * Section 3.6 of IEEE 754: one bit for the sign, five for the exponent and ten behind the point.
     */
    static float decode(short halfFloat) {
        int exponent = (halfFloat >> 10) & 0x1F;
        int fraction = halfFloat & 0x3FF;
        double value = (exponent == 0) ? Math.scalb(fraction, -24) : Math.scalb(1024 + fraction, exponent - 25);
        return (float) ((halfFloat < 0) ? -value : value);
    }

}
