package de.keksuccino.persephone.media.video.decoder.pixel;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ResidualLanesTest {

    @Test
    void everyResidualGetsRoundedAndClamped() {
        Random random = new Random(1);
        for (int shift = 1; shift <= 6; shift++) {
            for (int round = 0; round < 100_000; round++) {
                // Lots of blocks without clamping, and all possible values
                int limit = random.nextBoolean() ? (1 << (shift + 5)) : 32768;
                long pixels = random.nextLong();
                long expected = 0L;
                long even = 0L;
                long odd = 0L;
                boolean outside = false;
                for (int i = 0; i < 8; i++) {
                    int residual = random.nextInt(2 * limit) - limit;
                    int result = (int) ((pixels >>> (8 * i)) & 255) + ((residual + (1 << (shift - 1))) >> shift);
                    outside |= (result < 0) || (result > 255);
                    expected |= (long) Math.max(0, Math.min(result, 255)) << (8 * i);
                    if ((i & 1) == 0) {
                        even += (long) residual << (8 * i);
                    } else {
                        odd += (long) residual << (8 * (i - 1));
                    }
                }
                long evenSums = ResidualLanes.addEven(even, pixels, shift);
                long oddSums = ResidualLanes.addOdd(odd, pixels, shift);
                assertEquals(outside, ResidualLanes.isOutside(evenSums | oddSums, shift));
                if (!outside) assertEquals(expected, ResidualLanes.pack(evenSums, oddSums, shift));
                assertEquals(expected, ResidualLanes.addClamped(even, odd, pixels, shift));
            }
        }
    }

    @Test
    void constantsGetClampedToo() {
        Random random = new Random(1);
        for (int value = -300; value <= 300; value++) {
            for (int size = 4; size <= 32; size *= 2) {
                int stride = size + 8;
                byte[] expected = new byte[stride * (size + 2)];
                random.nextBytes(expected);
                byte[] actual = expected.clone();
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int i = ((y + 1) * stride) + 4 + x;
                        expected[i] = (byte) Math.max(0, Math.min((expected[i] & 255) + value, 255));
                    }
                }
                ConstantAdder.addToBlock(value, actual, stride + 4, stride, size, size);
                assertArrayEquals(expected, actual);
            }
        }
    }

}
