package de.keksuccino.persephone.media.video.vpx;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Compares {@link SubpelPredictor} and {@link ScaledPredictor}, which work with several pixels at once, with a simple version for single pixels that follows the specification.
 */
class SubpelPredictorTest {

    private static final int STRIDE = 152;
    /** Bytes of a picture, which is the source or the target. */
    private static final int PICTURE_SIZE = STRIDE * 144;
    /** Position of the block in the target and in the source. */
    private static final int ORIGIN = (4 * STRIDE) + 12;
    /** How many bytes there always are in front of and behind the pixels that a predictor needs, because it loads 8 pixels at once. */
    private static final int SLACK = 8;
    private static final int[] SIZES = {4, 8, 16, 32, 64};

    private final Random random = new Random(1);
    /** Enough for two pictures. Creating new random numbers for every picture would take most of the time of the tests. */
    private final byte[] randomPixels = new byte[2 * PICTURE_SIZE];
    private final SubpelPredictor predictor = new SubpelPredictor();
    private final ScaledPredictor scaled = new ScaledPredictor();
    /** The source after the horizontal filter. References can have twice the size of a block, and the filters read 8 more rows. */
    private final int[] rows = new int[((2 * 64) + 8) * 64];

    SubpelPredictorTest() {
        this.random.nextBytes(this.randomPixels);
    }

    @Test
    void allFiltersAndPositions() {
        for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.SIX_TAP; filter++) {
            // VP8 only has every second position
            int step = (filter == SubpelFilters.SIX_TAP) ? 2 : 1;
            for (int fractionX = 0; fractionX < 16; fractionX += step) {
                for (int fractionY = 0; fractionY < 16; fractionY += step) {
                    for (int width : SIZES) this.compare(this.createPixels(), filter, fractionX, 16, fractionY, 16, width, SIZES[this.random.nextInt(SIZES.length)]);
                }
            }
        }
    }

    @Test
    void scaledReferences() {
        for (int step = 1; step <= 32; step++) {
            for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.BILINEAR; filter++) {
                for (int width : SIZES) this.compare(this.createPixels(), filter, this.random.nextInt(16), step, this.random.nextInt(16), 1 + this.random.nextInt(32), width, SIZES[this.random.nextInt(SIZES.length)]);
            }
        }
    }

    /**
     * Pixels that give the largest and the smallest possible sums, also with blocks whose size isn't a power of 2.
     */
    @Test
    void extremePixels() {
        for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.SIX_TAP; filter++) {
            int step = (filter == SubpelFilters.SIX_TAP) ? 2 : 1;
            for (int fractionX = 0; fractionX < 16; fractionX += step) {
                for (int fractionY = 0; fractionY < 16; fractionY += step) {
                    for (int i = 0; i < 2; i++) {
                        byte[] pixels = this.createExtremePixels(SubpelFilters.index(filter, fractionX), SubpelFilters.index(filter, fractionY), i != 0);
                        this.compare(pixels, filter, fractionX, 16, fractionY, 16, 8 * this.random.nextInt(1, 9), 8 * this.random.nextInt(1, 9));
                    }
                }
            }
        }
    }

    /**
     * @param stepX Distance between two columns in the source, in units of 1/16 pixels.
     */
    private void compare(byte @NotNull [] source, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height) {
        boolean average = this.random.nextBoolean();
        byte[] expected = this.createPixels();
        byte[] actual = expected.clone();
        int count = ((fractionY + (stepY * (height - 1))) >> 4) + 8;
        for (int y = 0; y < count; y++) {
            for (int x = 0; x < width; x++) {
                int positionX = fractionX + (stepX * x);
                int first = ORIGIN + ((y - 3) * STRIDE) + (positionX >> 4) - 3;
                this.rows[(y * 64) + x] = filter(i -> source[first + i] & 255, SubpelFilters.index(filter, positionX & 15));
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int positionY = fractionY + (stepY * y);
                int first = ((positionY >> 4) * 64) + x;
                int pixel = filter(i -> this.rows[first + (i * 64)], SubpelFilters.index(filter, positionY & 15));
                int offset = ORIGIN + (y * STRIDE) + x;
                expected[offset] = (byte) (average ? (((expected[offset] & 255) + pixel + 1) >> 1) : pixel);
            }
        }
        boolean scaled = (stepX != 16) || (stepY != 16);
        // Scaled blocks always get filtered in both directions, and have at least 8 columns
        int beforeX = (scaled || (fractionX != 0)) ? 3 : 0;
        int beforeY = (scaled || (fractionY != 0)) ? 3 : 0;
        int lastX = ((fractionX + (stepX * ((scaled ? Math.max(width, 8) : width) - 1))) >> 4) + ((beforeX == 0) ? 0 : 4);
        int lastY = ((fractionY + (stepY * (height - 1))) >> 4) + ((beforeY == 0) ? 0 : 4);
        byte[] readable = createReadable(source, beforeX, beforeY, lastX, lastY);
        int position = SLACK + (beforeY * STRIDE) + beforeX;
        if (!scaled) {
            this.predictor.predict(readable, position, STRIDE, filter, fractionX, fractionY, width, height, actual, ORIGIN, STRIDE, average);
        } else {
            this.scaled.predict(readable, position, STRIDE, filter, fractionX, stepX, fractionY, stepY, width, height);
            this.predictor.predict(this.scaled.pixels, 0, ScaledPredictor.STRIDE, filter, 0, 0, width, height, actual, ORIGIN, STRIDE, average);
        }
        // The pixels around the block have to stay the same too
        assertArrayEquals(expected, actual, () -> "filter " + filter + ", position " + fractionX + " " + fractionY + ", step " + stepX + " " + stepY + ", size " + width + "x" + height);
    }

    /**
     * A copy of the source that ends {@link #SLACK} bytes in front of and behind the pixels that a predictor may read, so reading anything else throws an exception.
     *
     * @param lastX Position of the last column that may get read, relative to the block.
     */
    private static byte @NotNull [] createReadable(byte @NotNull [] source, int beforeX, int beforeY, int lastX, int lastY) {
        return Arrays.copyOfRange(source, ORIGIN - (beforeY * STRIDE) - beforeX - SLACK, ORIGIN + (lastY * STRIDE) + lastX + 1 + SLACK);
    }

    private static int filter(@NotNull IntUnaryOperator pixels, int index) {
        int sum = 0;
        for (int i = 0; i < 8; i++) sum += pixels.applyAsInt(i) * SubpelFilters.coefficient(index, i);
        return Math.max(0, Math.min((sum + 64) >> 7, 255));
    }

    /** Random pixels, or only black and white, which gives the largest possible sums. */
    private byte @NotNull [] createPixels() {
        int start = this.random.nextInt(PICTURE_SIZE);
        byte[] pixels = Arrays.copyOfRange(this.randomPixels, start, start + PICTURE_SIZE);
        if (this.random.nextBoolean()) {
            for (int i = 0; i < pixels.length; i++) pixels[i] >>= 7;
        }
        return pixels;
    }

    /**
     * Black and white pixels that repeat every 8 columns and rows. In every group of 8x8, there is one position where every pixel with a positive product of both coefficients is white and all others are black, or
     * the other way around.
     */
    private byte @NotNull [] createExtremePixels(int filterX, int filterY, boolean smallest) {
        byte[] pixels = new byte[PICTURE_SIZE];
        int shiftX = this.random.nextInt(8);
        int shiftY = this.random.nextInt(8);
        for (int i = 0; i < pixels.length; i++) {
            boolean positiveX = SubpelFilters.coefficient(filterX, ((i % STRIDE) + shiftX) & 7) >= 0;
            boolean positiveY = SubpelFilters.coefficient(filterY, ((i / STRIDE) + shiftY) & 7) >= 0;
            pixels[i] = (byte) (((positiveX == positiveY) != smallest) ? 255 : 0);
        }
        return pixels;
    }

}
