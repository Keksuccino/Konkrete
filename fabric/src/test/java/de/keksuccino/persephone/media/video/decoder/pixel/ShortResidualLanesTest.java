package de.keksuccino.persephone.media.video.decoder.pixel;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The same as {@link ResidualLanesTest} for pixels with 10 to 12 bits. */
class ShortResidualLanesTest {

    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void everyResidualGetsRoundedAndClamped(int bitDepth) {
        Random random = new Random(1);
        int maximum = (1 << bitDepth) - 1;
        for (int shift = 1; shift <= 6; shift++) {
            // The range that the class promises, after the shift
            int lowest = -32768 << shift;
            int highest = 28672 << shift;
            for (int round = 0; round < 50_000; round++) {
                // Lots of pixels without clamping, and all possible values
                int limit = random.nextBoolean() ? ((maximum + 1) << shift) : highest;
                long pixels = 0L;
                long expected = 0L;
                long even = 0L;
                long odd = 0L;
                for (int i = 0; i < 4; i++) {
                    int pixel = random.nextInt(maximum + 1);
                    int residual = switch (random.nextInt(8)) {
                        case 0 -> lowest;
                        case 1 -> highest;
                        default -> random.nextInt(2 * limit) - limit;
                    };
                    int result = pixel + ((residual + (1 << (shift - 1))) >> shift);
                    pixels |= (long) pixel << (16 * i);
                    expected |= (long) Math.max(0, Math.min(result, maximum)) << (16 * i);
                    if ((i & 1) == 0) {
                        even += (long) residual << (16 * i);
                    } else {
                        odd += (long) residual << (16 * (i - 1));
                    }
                }
                long lanes = ShortResidualLanes.pack(even, odd, ShortResidualLanes.bias(shift), shift);
                assertEquals(expected, ShortResidualLanes.add(lanes, pixels, maximum * ShortLanes.LANES));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void constantsGetClampedToo(int bitDepth) {
        Random random = new Random(1);
        int maximum = (1 << bitDepth) - 1;
        for (int round = 0; round < 2000; round++) {
            int width = 4 << random.nextInt(5);
            int height = 4 << random.nextInt(3);
            int value = switch (random.nextInt(4)) {
                case 0 -> random.nextInt();
                case 1 -> random.nextInt(21) - 10;
                default -> random.nextInt(2 * maximum) - maximum;
            };
            int stride = (2 * width) + 16;
            byte[] expected = new byte[stride * (height + 2)];
            for (int i = 0; i < expected.length; i += 2) {
                int pixel = random.nextInt(8);
                ShortLanes.setPixel(expected, i, (pixel == 0) ? 0 : (pixel == 1) ? maximum : random.nextInt(maximum + 1));
            }
            byte[] actual = expected.clone();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int i = ((y + 1) * stride) + 8 + (2 * x);
                    ShortLanes.setPixel(expected, i, (int) Math.max(0L, Math.min(ShortLanes.getPixel(expected, i) + (long) value, maximum)));
                }
            }
            ShortConstantAdder.addToBlock(value, actual, stride + 8, stride, width, height, maximum);
            assertArrayEquals(expected, actual);
        }
    }

}
