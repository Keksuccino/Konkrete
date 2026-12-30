package de.keksuccino.persephone.media.video.vpx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares {@link ShortSubpelPredictor} and {@link ShortScaledPredictor}, which work with several pixels at once, with a simple version for single pixels that follows section 8.5.2.4 of the VP9 specification.
 */
class ShortSubpelPredictorTest {

    /** Size of the pictures in pixels. References can have twice the size of a block with 64x64 pixels, and the filters read 8 more pixels. */
    private static final int WIDTH = 160;
    private static final int HEIGHT = 144;
    /** Position of the block in both pictures. */
    private static final int X = 12;
    private static final int Y = 5;
    private static final int ORIGIN = ((Y * WIDTH) + X) * 2;
    private static final int WHOLE_PIXEL = ShortScaledPredictor.WHOLE_PIXEL;
    private static final int[] SIZES = {4, 8, 16, 24, 32, 64};

    private final Random random = new Random(1);
    /** Random numbers with 12 bits, two times as many as a picture has pixels. Creating new ones for every picture would take most of the time of the tests. */
    private final int[] randomPixels = this.random.ints(2 * WIDTH * HEIGHT, 0, 4096).toArray();
    private final short[] source = new short[WIDTH * HEIGHT];
    private final short[] expected = new short[WIDTH * HEIGHT];
    private final byte[] sourceBytes = new byte[2 * WIDTH * HEIGHT];
    private final byte[] actual = new byte[2 * WIDTH * HEIGHT];
    private final int[] rows = new int[HEIGHT * 64];
    /** Every call uses them again, like in the decoder. */
    private final ShortSubpelPredictor predictor = new ShortSubpelPredictor();
    private final ShortLargeBlockPredictor large = new ShortLargeBlockPredictor();
    private ShortScaledPredictor scaled;
    private int maximum;

    private void setBitDepth(int bitDepth) {
        this.maximum = (1 << bitDepth) - 1;
        this.scaled = new ShortScaledPredictor(bitDepth);
    }

    private interface FilterTest {

        void run(int filter, int fractionX, int fractionY);

    }

    private static void forAllFilters(FilterTest test) {
        for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.BILINEAR; filter++) {
            for (int fractionX = 0; fractionX < 16; fractionX++) {
                for (int fractionY = 0; fractionY < 16; fractionY++) test.run(filter, fractionX, fractionY);
            }
        }
    }

    private int randomSize() {
        return SIZES[this.random.nextInt(SIZES.length)];
    }

    // Pixels

    /** Random pixels, or only the lowest and the highest ones. */
    private void createPixels() {
        boolean extreme = this.random.nextBoolean();
        int start = this.random.nextInt(this.source.length);
        for (int i = 0; i < this.source.length; i++) {
            int value = this.randomPixels[start + i];
            this.source[i] = (short) (extreme ? ((value & 1) * this.maximum) : (value & this.maximum));
        }
        this.finishPixels();
    }

    /**
     * The lowest and the highest pixels in a pattern that repeats every 8 columns and rows. In every group of 8x8, there is one position where every pixel with a positive product of both coefficients is the highest
     * one and all others are 0, or the other way around. That gives the largest and the smallest possible sums.
     */
    private void createExtremePixels(int filterX, int filterY, boolean smallest) {
        int shiftX = this.random.nextInt(8);
        int shiftY = this.random.nextInt(8);
        for (int y = 0; y < HEIGHT; y++) {
            boolean positiveY = SubpelFilters.coefficient(filterY, (y + shiftY) & 7) >= 0;
            for (int x = 0; x < WIDTH; x++) {
                boolean positiveX = SubpelFilters.coefficient(filterX, (x + shiftX) & 7) >= 0;
                this.source[(y * WIDTH) + x] = (short) (((positiveX == positiveY) != smallest) ? this.maximum : 0);
            }
        }
        this.finishPixels();
    }

    private void finishPixels() {
        int start = this.random.nextInt(this.source.length);
        for (int i = 0; i < this.source.length; i++) {
            this.expected[i] = (short) (this.randomPixels[start + i] & this.maximum);
            SHORTS.set(this.sourceBytes, 2 * i, this.source[i]);
            SHORTS.set(this.actual, 2 * i, this.expected[i]);
        }
    }

    // Checks

    private interface Kernel {

        void predict(byte[] source, int position, boolean average);

    }

    /**
     * Checks the whole picture, so also that nothing outside of the block changed.
     *
     * @param padding How many bytes the kernel can read in front of the pixels that the filters need, and behind them.
     */
    private void check(int padding, int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height, Kernel kernel) {
        boolean average = this.random.nextInt(3) == 0;
        int lastRow = ((fractionY + (stepY * (height - 1))) >> 4) + 7;
        for (int y = 0; y <= lastRow; y++) {
            for (int x = 0; x < width; x++) {
                int position = fractionX + (stepX * x);
                int first = ((Y + y - 3) * WIDTH) + X + (position >> 4) - 3;
                this.rows[(y * 64) + x] = this.filter(SubpelFilters.index(filter, position & 15), i -> this.source[first + i]);
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int position = fractionY + (stepY * y);
                int column = x;
                int pixel = this.filter(SubpelFilters.index(filter, position & 15), i -> this.rows[(((position >> 4) + i) * 64) + column]);
                int index = ((Y + y) * WIDTH) + X + x;
                this.expected[index] = (short) (average ? ((this.expected[index] + pixel + 1) >> 1) : pixel);
            }
        }
        // The array ends where the kernel must not read anymore
        int marginX = ((fractionX != 0) || (stepX != WHOLE_PIXEL)) ? 1 : 0;
        int marginY = ((fractionY != 0) || (stepY != WHOLE_PIXEL)) ? 1 : 0;
        int start = ORIGIN - (3 * marginY * 2 * WIDTH) - (3 * marginX * 2) - padding;
        int lastPixel = ((((fractionY + (stepY * (height - 1))) >> 4) + (4 * marginY)) * WIDTH) + ((fractionX + (stepX * (width - 1))) >> 4) + (4 * marginX);
        kernel.predict(Arrays.copyOfRange(this.sourceBytes, start, ORIGIN + (2 * lastPixel) + 2 + padding), ORIGIN - start, average);
        for (int i = 0; i < this.expected.length; i++) {
            int value = (short) SHORTS.get(this.actual, 2 * i);
            if (value == this.expected[i]) continue;
            assertEquals(this.expected[i], value, "filter " + filter + ", position " + fractionX + " " + fractionY + ", step " + stepX + " " + stepY + ", size " + width + "x" + height + ", average " + average + ", pixel " + ((i % WIDTH) - X) + " " + ((i / WIDTH) - Y));
        }
    }

    private interface Pixels {

        int get(int i);

    }

    private int filter(int index, Pixels pixels) {
        int sum = 0;
        for (int i = 0; i < 8; i++) {
            int coefficient = SubpelFilters.coefficient(index, i);
            if (coefficient != 0) sum += pixels.get(i) * coefficient;
        }
        return Math.max(0, Math.min((sum + 64) >> 7, this.maximum));
    }

    private void checkSubpel(int filter, int fractionX, int fractionY, int width, int height) {
        this.check(8, filter, fractionX, WHOLE_PIXEL, fractionY, WHOLE_PIXEL, width, height, (source, position, average) -> this.predictor.predict(source, position, 2 * WIDTH, filter, fractionX, fractionY, width, height, this.actual, ORIGIN, 2 * WIDTH, average));
    }

    /**
     * {@link ShortSubpelPredictor} only uses the kernel for large blocks above a size that depends on the processor. So this calls it directly.
     *
     * @return False if the kernel can't do these filters.
     */
    private boolean checkLarge(int filter, int fractionX, int fractionY, int width, int height) {
        int x = SubpelFilters.index(filter, fractionX);
        int y = SubpelFilters.index(filter, fractionY);
        if (((fractionX | fractionY) == 0) || ShortSubpelFilters.isWide(x) || ShortSubpelFilters.isWide(y)) return false;
        this.check(8, filter, fractionX, WHOLE_PIXEL, fractionY, WHOLE_PIXEL, width, height, (source, position, average) -> this.large.predict(source, position, 2 * WIDTH, x, y, width, height, this.actual, ORIGIN, 2 * WIDTH, average));
        return true;
    }

    private void checkScaled(int filter, int fractionX, int stepX, int fractionY, int stepY, int width, int height) {
        this.check(0, filter, fractionX, stepX, fractionY, stepY, width, height, (source, position, average) -> this.scaled.predict(source, position, 2 * WIDTH, filter, fractionX, stepX, fractionY, stepY, width, height, this.actual, ORIGIN, 2 * WIDTH, average));
    }

    // Tests

    @Test
    void allFiltersAndSizes() {
        this.setBitDepth(10);
        forAllFilters((filter, fractionX, fractionY) -> {
            this.createPixels();
            this.checkSubpel(filter, fractionX, fractionY, this.randomSize(), this.randomSize());
            this.createPixels();
            this.checkLarge(filter, fractionX, fractionY, this.randomSize(), this.randomSize());
        });
        for (int width : SIZES) {
            for (int height : SIZES) {
                for (int directions = 0; directions < 4; directions++) {
                    this.createPixels();
                    this.checkSubpel(this.random.nextInt(4), (directions & 1) * (1 + this.random.nextInt(15)), (directions >> 1) * (1 + this.random.nextInt(15)), width, height);
                }
            }
        }
    }

    @Test
    void largestAndSmallestSums() {
        this.setBitDepth(10);
        forAllFilters((filter, fractionX, fractionY) -> {
            for (int i = 0; i < 4; i++) {
                this.createExtremePixels(SubpelFilters.index(filter, fractionX), SubpelFilters.index(filter, fractionY), (i & 1) != 0);
                if ((i < 2) || !this.checkLarge(filter, fractionX, fractionY, 8, 9)) this.checkSubpel(filter, fractionX, fractionY, 8, 9);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void scaledReferences(int bitDepth) {
        this.setBitDepth(bitDepth);
        for (int step = 1; step <= 32; step++) {
            for (int filter = SubpelFilters.REGULAR; filter <= SubpelFilters.BILINEAR; filter++) {
                this.createPixels();
                this.checkScaled(filter, this.random.nextInt(16), step, this.random.nextInt(16), 1 + this.random.nextInt(32), this.randomSize(), this.randomSize());
            }
        }
    }

    /** With 12 bits, the kernel for scaled references also does everything else. */
    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void wholePixelSteps(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllFilters((filter, fractionX, fractionY) -> {
            this.createPixels();
            this.checkScaled(filter, fractionX, WHOLE_PIXEL, fractionY, WHOLE_PIXEL, SIZES[this.random.nextInt(3)], SIZES[this.random.nextInt(3)]);
            for (int i = 0; i < 2; i++) {
                this.createExtremePixels(SubpelFilters.index(filter, fractionX), SubpelFilters.index(filter, fractionY), i != 0);
                this.checkScaled(filter, fractionX, WHOLE_PIXEL, fractionY, WHOLE_PIXEL, 8, 9);
            }
        });
    }

}
