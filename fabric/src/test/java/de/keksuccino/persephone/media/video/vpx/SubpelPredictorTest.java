package de.keksuccino.persephone.media.video.vpx;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Compares {@link SubpelPredictor} and {@link ScaledPredictor}, which work with several pixels at once, with a simple version for single pixels that follows the specification.
 */
class SubpelPredictorTest {

    private static final int STRIDE = 152;
    /** Position of the block in the target and in the source. */
    private static final int ORIGIN = (4 * STRIDE) + 12;
    private static final int[] SIZES = {4, 8, 16, 32, 64};

    private final Random random = new Random(1);
    private final SubpelPredictor predictor = new SubpelPredictor();

    @Test
    void allFiltersAndPositions() {
        for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.SIX_TAP; filter++) {
            // VP8 only has every second position
            int step = (filter == SubpelFilters.SIX_TAP) ? 2 : 1;
            for (int fractionX = 0; fractionX < 16; fractionX += step) {
                for (int fractionY = 0; fractionY < 16; fractionY += step) {
                    for (int width : SIZES) this.compare(filter, fractionX, 16, fractionY, 16, width);
                }
            }
        }
    }

    @Test
    void scaledReferences() {
        for (int step = 1; step <= 32; step++) {
            for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.BILINEAR; filter++) {
                for (int width : SIZES) this.compare(filter, this.random.nextInt(16), step, this.random.nextInt(16), 1 + this.random.nextInt(32), width);
            }
        }
    }

    /**
     * @param stepX Distance between two columns in the source, in units of 1/16 pixels.
     */
    private void compare(int filter, int fractionX, int stepX, int fractionY, int stepY, int width) {
        int height = SIZES[this.random.nextInt(SIZES.length)];
        boolean average = this.random.nextBoolean();
        byte[] source = this.createPixels();
        byte[] expected = this.createPixels();
        byte[] actual = expected.clone();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int positionX = fractionX + (stepX * x);
                int positionY = fractionY + (stepY * y);
                int[] column = new int[8];
                for (int i = 0; i < 8; i++) column[i] = filter(source, ORIGIN + (((positionY >> 4) + i - 3) * STRIDE) + (positionX >> 4), SubpelFilters.index(filter, positionX & 15));
                int pixel = filter(column, SubpelFilters.index(filter, positionY & 15));
                int offset = ORIGIN + (y * STRIDE) + x;
                expected[offset] = (byte) (average ? (((expected[offset] & 255) + pixel + 1) >> 1) : pixel);
            }
        }
        if ((stepX == 16) && (stepY == 16)) {
            this.predictor.predict(source, ORIGIN, STRIDE, filter, fractionX, fractionY, width, height, actual, ORIGIN, STRIDE, average);
        } else {
            ScaledPredictor scaled = new ScaledPredictor();
            scaled.predict(source, ORIGIN, STRIDE, filter, fractionX, stepX, fractionY, stepY, width, height);
            this.predictor.predict(scaled.pixels, 0, ScaledPredictor.STRIDE, filter, 0, 0, width, height, actual, ORIGIN, STRIDE, average);
        }
        // The pixels around the block have to stay the same too
        assertArrayEquals(expected, actual, () -> "filter " + filter + ", position " + fractionX + " " + fractionY + ", step " + stepX + " " + stepY + ", size " + width + "x" + height);
    }

    private static int filter(byte @NotNull [] pixels, int position, int index) {
        int[] values = new int[8];
        for (int i = 0; i < 8; i++) values[i] = pixels[position + i - 3] & 255;
        return filter(values, index);
    }

    private static int filter(int @NotNull [] pixels, int index) {
        int sum = 0;
        for (int i = 0; i < 8; i++) sum += pixels[i] * SubpelFilters.coefficient(index, i);
        return Math.max(0, Math.min((sum + 64) >> 7, 255));
    }

    /** Random pixels, or only black and white, which gives the largest possible sums. */
    private byte @NotNull [] createPixels() {
        byte[] pixels = new byte[STRIDE * 144];
        this.random.nextBytes(pixels);
        if (this.random.nextBoolean()) {
            for (int i = 0; i < pixels.length; i++) pixels[i] >>= 7;
        }
        return pixels;
    }

}
