package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Crc16Test {

    private static final int POLYNOMIAL = 0x18005;

    @Test
    void allLengthsGiveTheSameAsTheDefinition() {
        byte[] data = new byte[700];
        new Random(1L).nextBytes(data);
        Crc16 crc = new Crc16();
        int expected = 0;
        for (int end = 0; end < data.length; end++) {
            assertEquals(expected, crc.calculate(data, 0, end));
            expected ^= (data[end] & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) expected = (expected << 1) ^ (((expected & 0x8000) != 0) ? POLYNOMIAL : 0);
        }
    }

    @Test
    void dataWithItsChecksumGivesZero() {
        byte[] data = new byte[5000];
        new Random(2L).nextBytes(data);
        Crc16 crc = new Crc16();
        int checksum = crc.calculate(data, 5, 4100);
        data[4100] = (byte) (checksum >> 8);
        data[4101] = (byte) checksum;
        assertEquals(0, crc.calculate(data, 5, 4102));
    }

}
