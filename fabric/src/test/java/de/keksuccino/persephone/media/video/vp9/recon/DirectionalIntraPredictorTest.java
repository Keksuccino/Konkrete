package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Compares the predictor, which copies overlapping parts of a line, with the formulas for single pixels (section 8.5.1 of the specification).
 */
class DirectionalIntraPredictorTest {

    private static final int STRIDE = 56;
    private static final int ORIGIN = (2 * STRIDE) + 10;
    private static final int ROUNDS = 200;

    @Test
    void allModesAndSizes() {
        DirectionalIntraPredictor predictor = new DirectionalIntraPredictor();
        Random random = new Random(1);
        for (int mode = Vp9Constants.D45_PRED; mode <= Vp9Constants.D63_PRED; mode++) {
            for (int size = 4; size <= 32; size *= 2) {
                for (int round = 0; round < ROUNDS; round++) {
                    byte[] above = new byte[64 + 8];
                    byte[] left = new byte[32 * STRIDE];
                    byte[] expected = new byte[STRIDE * 40];
                    random.nextBytes(above);
                    random.nextBytes(left);
                    random.nextBytes(expected);
                    byte[] actual = expected.clone();
                    // The pixels around the corner: 0 is the corner, positive numbers go to the right, negative ones down. Only 4x4 blocks have their own pixels above right.
                    int[] edge = new int[2 * 64 + 1];
                    edge[64] = random.nextInt(256);
                    for (int i = 0; i < 64; i++) {
                        edge[65 + i] = above[1 + Math.min(i, (size == 4) ? 7 : (size - 1))] & 255;
                        edge[63 - i] = left[Math.min(i, size - 1) * STRIDE] & 255;
                    }
                    for (int y = 0; y < size; y++) {
                        for (int x = 0; x < size; x++) expected[ORIGIN + (y * STRIDE) + x] = (byte) predict(mode, size, x, y, edge);
                    }
                    predictor.predict(actual, ORIGIN, STRIDE, size, mode, above, 1, left, 0, STRIDE, edge[64]);
                    assertArrayEquals(expected, actual, "mode " + mode + ", size " + size);
                }
            }
        }
    }

    private static int predict(int mode, int size, int x, int y, int @NotNull [] edge) {
        int above = 65;
        int left = 63;
        return switch (mode) {
            // The last pixel isn't an average
            case Vp9Constants.D45_PRED -> ((x + y + 2) < (2 * size)) ? average3(edge, above + x + y + 1) : edge[above + (2 * size) - 1];
            case Vp9Constants.D63_PRED -> ((y & 1) != 0) ? average3(edge, above + x + (y >> 1) + 1) : average2(edge, above + x + (y >> 1));
            case Vp9Constants.D207_PRED -> ((x & 1) != 0) ? average3(edge, left - y - (x >> 1) - 1) : average2(edge, left - y - (x >> 1) - 1);
            case Vp9Constants.D135_PRED -> average3(edge, 64 + x - y);
            case Vp9Constants.D117_PRED -> {
                int column = x - (y >> 1);
                if (column < 0) yield average3(edge, left + 2 - y + (2 * x));
                yield ((y & 1) != 0) ? average3(edge, 64 + column) : average2(edge, 64 + column);
            }
            default -> {
                int row = y - (x >> 1);
                if (row < 0) yield average3(edge, 64 + x - 1 - (2 * y));
                yield ((x & 1) != 0) ? average3(edge, 64 - row) : average2(edge, left - row);
            }
        };
    }

    private static int average2(int @NotNull [] edge, int first) {
        return (edge[first] + edge[first + 1] + 1) >> 1;
    }

    private static int average3(int @NotNull [] edge, int middle) {
        return (edge[middle - 1] + (2 * edge[middle]) + edge[middle + 1] + 2) >> 2;
    }

}
