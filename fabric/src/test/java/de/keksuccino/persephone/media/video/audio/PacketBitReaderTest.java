package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketBitReaderTest {

    private final PacketBitReader reader = new PacketBitReader();

    @Test
    void numbersOfAllSizesAreCorrectAtAllPositions() {
        byte[] data = new byte[64];
        new Random(1L).nextBytes(data);
        int offset = 5;
        int size = 40;
        BigInteger bits = new BigInteger(1, data);
        this.reader.start(data, offset, size);
        for (int position = 0; position < (size * 8); position++) {
            for (int count = 0; count <= Math.min(32, (size * 8) - position); count++) {
                BigInteger number = bits.shiftRight(((data.length - offset) * 8) - position - count).and(BigInteger.ONE.shiftLeft(count).subtract(BigInteger.ONE));
                this.reader.setPosition(position);
                assertEquals(number.intValue(), this.reader.read(count));
                assertEquals(position + count, this.reader.getPosition());
                if (count == 0) continue;
                this.reader.setPosition(position);
                assertEquals((number.testBit(count - 1) ? number.subtract(BigInteger.ONE.shiftLeft(count)) : number).intValue(), this.reader.readSigned(count));
                assertEquals(position + count, this.reader.getPosition());
            }
        }
        assertFalse(this.reader.isExhausted());
    }

    @Test
    void unaryNumbersCanBeLongerThanOneLoad() {
        for (int zeros = 0; zeros < 300; zeros++) {
            byte[] data = new byte[40];
            int position = zeros % 11;
            int one = position + zeros;
            data[one >> 3] |= (byte) (0x80 >> (one & 7));
            this.reader.start(data, 0, data.length);
            this.reader.setPosition(position);
            assertEquals(zeros, this.reader.readUnary());
            assertEquals(one + 1, this.reader.getPosition());
            assertFalse(this.reader.isExhausted());
            // There is no other 1
            this.reader.readUnary();
            assertTrue(this.reader.isExhausted());
        }
    }

    @Test
    void readsBehindTheEndGiveZerosAndExhaustTheReader() {
        byte[] data = new byte[100];
        Arrays.fill(data, (byte) 0xFF);
        // The longer packet before must not be visible behind the end of the next one
        this.reader.start(data, 0, data.length);
        this.reader.start(data, 0, 3);
        this.reader.skip(20);
        assertEquals(0xF0, this.reader.read(8));
        assertTrue(this.reader.isExhausted());
        for (int i = 0; i < 1000; i++) {
            assertEquals(0, this.reader.read(32));
            assertTrue(this.reader.isExhausted());
        }
        this.reader.start(data, 0, 3);
        this.reader.skip(24);
        assertFalse(this.reader.isExhausted());
        this.reader.skip(Integer.MAX_VALUE);
        assertTrue(this.reader.isExhausted());
        this.reader.start(data, 7, 0);
        assertFalse(this.reader.isExhausted());
        assertFalse(this.reader.readFlag());
        assertTrue(this.reader.isExhausted());
    }

    @Test
    void alignmentOnlyMovesInsideOfBytes() {
        this.reader.start(new byte[8], 0, 8);
        for (int position = 0; position <= 17; position++) {
            this.reader.setPosition(position);
            this.reader.alignToByte();
            assertEquals(((position + 7) / 8) * 8, this.reader.getPosition());
        }
    }

}
