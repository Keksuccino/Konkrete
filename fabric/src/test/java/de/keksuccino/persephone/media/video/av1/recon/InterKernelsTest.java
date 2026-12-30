package de.keksuccino.persephone.media.video.av1.recon;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares every kernel with {@link InterReference} for all bit depths. Real videos nearly never have the pixels that get close to the limits of the lanes, so a wrong bias would stay unnoticed there. The most
 * important tests use the worst possible pixels instead: for every coefficient the lowest or the highest value, by its sign.
 */
class InterKernelsTest {

    /** Distance between two rows of the source in pixels, and the position of the predicted block in it. */
    private static final int SOURCE_STRIDE = 296;
    private static final int SOURCE_ROWS = 280;
    private static final int SOURCE_START = (12 * SOURCE_STRIDE) + 12;
    /** Reference frames have at least this many bytes in front of and behind the pixels that a kernel needs. */
    private static final int SOURCE_PADDING = 8;
    /** Distance between two rows of the target in bytes, and the position of the block in it. */
    private static final int TARGET_STRIDE = 304;
    private static final int TARGET_START = (2 * TARGET_STRIDE) + 24;
    private static final int[] WIDTHS = {2, 4, 8, 16, 32, 64, 128};
    private static final byte UNTOUCHED = 85;

    private final Random random = new Random(1);
    private int bitDepth;
    private int bytes;
    private InterReference reference;
    private InterKernels kernels;
    private final int[] pixels = new int[SOURCE_STRIDE * SOURCE_ROWS];
    private final byte[] source = new byte[2 * SOURCE_STRIDE * SOURCE_ROWS];
    private final byte[] target = new byte[TARGET_STRIDE * 134];

    private void setBitDepth(int bitDepth) {
        this.bitDepth = bitDepth;
        this.bytes = (bitDepth == 8) ? 1 : 2;
        this.reference = new InterReference(bitDepth);
        this.kernels = (bitDepth == 8) ? new ByteInterKernels() : new ShortInterKernels(bitDepth);
    }

    // Filters

    /** Every filter alone and in several pairs, with the pixels that make both filters as large and as small as possible. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void subpelFiltersAreExactWithExtremePixels(int bitDepth) {
        this.setBitDepth(bitDepth);
        for (int x = 0; x < 96; x++) {
            for (int y : this.partners(x)) this.checkExtremes(x, y, 8, 8);
        }
    }

    /** The same for blocks that are large enough for the kernels with long loops. Only ARM uses them. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10})
    void subpelFiltersOfLargeBlocksAreExactWithExtremePixels(int bitDepth) {
        this.setBitDepth(bitDepth);
        // Only one of the filters that belong together per block, because these blocks need more time
        for (int x = this.random.nextInt(2); x < 96; x += 2) this.checkExtremes(x, this.partners(x)[(x >> 1) % 5], 32, 16);
    }

    /**
     * Vertical filters for a horizontal one: none, the sharp filter in the middle between two pixels, which has the largest sums, the same filter, and two others.
     */
    private int[] partners(int x) {
        return new int[] {0, 40, x, (x + 17) % 96, this.random.nextInt(96)};
    }

    /**
     * Checks one pair of filters with all kinds of extreme pixels.
     *
     * @param x Number of the horizontal filter: 16 times the row of Subpel_Filters plus the fraction.
     */
    void checkExtremes(int x, int y, int width, int height) {
        for (int pattern = 0; pattern < 6; pattern++) {
            if (pattern < 4) {
                this.fillWithExtremes(x, y, width, height, (pattern & 1) != 0, (pattern & 2) != 0);
            } else {
                this.fillWithExtremeRemainders(x, y, width, height, (pattern & 1) != 0);
            }
            this.checkSubpel(x >> 4, x & 15, y >> 4, y & 15, width, height);
        }
    }

    /**
     * Fills the source with the lowest and the highest pixels, so that the sums of one pixel in every area of 8x8 pixels are the largest or smallest possible ones.
     *
     * @param rest Some kernels handle a part of the two large coefficients in the middle on their own. This makes the sum of the rest as large or small as possible, instead of the whole one.
     */
    private void fillWithExtremes(int x, int y, int width, int height, boolean lowest, boolean rest) {
        int shiftX = this.random.nextInt(8);
        int shiftY = this.random.nextInt(8);
        int center = rest ? 64 : 0;
        for (int row = -3; row < (height + 4); row++) {
            int tapY = Math.floorMod(row + 3 - shiftY, 8);
            boolean positiveY = (InterReference.subpelFilter(y >> 4, y & 15, tapY) - (((tapY == 3) || (tapY == 4)) ? center : 0)) > 0;
            for (int column = -3; column < (width + 4); column++) {
                int tapX = Math.floorMod(column + 3 - shiftX, 8);
                boolean positiveX = (InterReference.subpelFilter(x >> 4, x & 15, tapX) - (((tapX == 3) || (tapX == 4)) ? center : 0)) > 0;
                this.setPixel(SOURCE_START + (row * SOURCE_STRIDE) + column, ((positiveX == positiveY) != lowest) ? this.maximum() : 0);
            }
        }
    }

    /**
     * Kernels can split the results of the horizontal filter into a higher and a lower part, and filter both separately. This makes the lower 6 bits of the results as large or small as possible, by the sign of
     * their vertical coefficient. That works for one column of the block, all others have random pixels.
     */
    private void fillWithExtremeRemainders(int x, int y, int width, int height, boolean lowest) {
        this.fillRandomly(SOURCE_START - (3 * SOURCE_STRIDE) - 3, width + 7, height + 7);
        int column = this.random.nextInt(width);
        int shiftY = this.random.nextInt(8);
        for (int row = -3; row < (height + 4); row++) {
            boolean large = (InterReference.subpelFilter(y >> 4, y & 15, Math.floorMod(row + 3 - shiftY, 8)) > 0) != lowest;
            // Any other pixels have the wanted result in 1 of 64 cases, except for whole pixels, which always have the same remainders
            for (int attempt = 0; attempt < 300; attempt++) {
                int sum = 0;
                for (int tap = 0; tap < 8; tap++) sum += InterReference.subpelFilter(x >> 4, x & 15, tap) * this.pixels[SOURCE_START + (row * SOURCE_STRIDE) + column + tap - 3];
                if ((InterReference.round2(sum, (this.bitDepth == 12) ? 5 : 3) & 63) == (large ? 63 : 0)) break;
                for (int tap = 2; tap < 6; tap++) this.setPixel(SOURCE_START + (row * SOURCE_STRIDE) + column + tap - 3, this.random.nextInt(this.maximum() + 1));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void subpelFiltersWorkWithAllSizes(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.fillRandomly();
        for (int width : WIDTHS) {
            for (int height = 2; height <= 128; height *= 2) {
                // Blocks at the bottom of a frame can have any height
                int rows = this.random.nextBoolean() ? height : (1 + this.random.nextInt(height));
                // One filter less is enough for the largest blocks, where the plain code of the reference is slow
                for (int fractions = ((width * height) > 2048) ? 2 : 0; fractions < 4; fractions++) {
                    int fractionX = ((fractions & 1) == 0) ? 0 : (1 + this.random.nextInt(15));
                    int fractionY = ((fractions & 2) == 0) ? 0 : (1 + this.random.nextInt(15));
                    this.checkSubpel(this.random.nextInt(6), fractionX, this.random.nextInt(6), fractionY, width, rows);
                }
            }
        }
    }

    /** Predicts a block of the source as pixels, as predictions, and as the average with other predictions. */
    private void checkSubpel(int filterX, int fractionX, int filterY, int fractionY, int width, int height) {
        int stride = SOURCE_STRIDE * this.bytes;
        int beforeX = (fractionX == 0) ? 0 : 3;
        int beforeY = (fractionY == 0) ? 0 : 3;
        byte[] source = this.readableSource(SOURCE_START - (beforeY * SOURCE_STRIDE) - beforeX, width + ((fractionX == 0) ? 0 : 7), height + ((fractionY == 0) ? 0 : 7));
        int position = SOURCE_PADDING + (beforeY * stride) + (beforeX * this.bytes);
        long[] predictions = this.newPredictions(width, height);
        int[] expected = this.reference.predict(this.pixels, SOURCE_START, SOURCE_STRIDE, filterX, fractionX << 6, 1024, filterY, fractionY << 6, 1024, width, height, false);
        this.clearTarget();
        this.kernels.subpel(source, position, stride, filterX, fractionX, filterY, fractionY, width, height, this.target, TARGET_START, TARGET_STRIDE, null);
        this.checkTarget(width, height, true, (x, y) -> this.reference.clip1(expected[(y * width) + x]));
        int[] prediction = this.reference.predict(this.pixels, SOURCE_START, SOURCE_STRIDE, filterX, fractionX << 6, 1024, filterY, fractionY << 6, 1024, width, height, true);
        this.kernels.subpel(source, position, stride, filterX, fractionX, filterY, fractionY, width, height, null, 0, 0, predictions);
        this.checkPredictions(prediction, predictions, width, height);
        int[] first = this.randomPredictions(width, height);
        this.clearTarget();
        this.kernels.subpel(source, position, stride, filterX, fractionX, filterY, fractionY, width, height, this.target, TARGET_START, TARGET_STRIDE, this.pack(first, width, height));
        this.checkTarget(width, height, true, (x, y) -> this.reference.average(first[(y * width) + x], prediction[(y * width) + x]));
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void scaledReferencesAreExact(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.checkScaled(100);
    }

    void checkScaled(int rounds) {
        for (int round = 0; round < rounds; round++) {
            if ((round % 20) == 0) this.fillRandomly();
            int width = WIDTHS[this.random.nextInt(WIDTHS.length)];
            int height = 1 + this.random.nextInt(this.random.nextBoolean() ? 16 : 128);
            // Reference frames are at most 2 times as large and 16 times as small
            int stepX = (this.random.nextInt(4) == 0) ? 2048 : (64 + this.random.nextInt(1985));
            int stepY = (this.random.nextInt(4) == 0) ? 2048 : (64 + this.random.nextInt(1985));
            int filterX = this.random.nextInt(6);
            int filterY = this.random.nextInt(6);
            int fractionX = this.random.nextInt(1024);
            int fractionY = this.random.nextInt(1024);
            int columns = ((fractionX + (stepX * (width - 1))) >> 10) + 8;
            byte[] source = this.readableSource(SOURCE_START - (3 * SOURCE_STRIDE) - 3, columns, ((fractionY + (stepY * (height - 1))) >> 10) + 8);
            int position = SOURCE_PADDING + (((3 * SOURCE_STRIDE) + 3) * this.bytes);
            for (int compound = 0; compound < 2; compound++) {
                int[] expected = this.reference.predict(this.pixels, SOURCE_START, SOURCE_STRIDE, filterX, fractionX, stepX, filterY, fractionY, stepY, width, height, compound != 0);
                if (compound == 0) {
                    this.clearTarget();
                    this.kernels.scaled(source, position, SOURCE_STRIDE * this.bytes, filterX, fractionX, stepX, filterY, fractionY, stepY, width, height, this.target, TARGET_START, TARGET_STRIDE, null);
                    this.checkTarget(width, height, true, (x, y) -> this.reference.clip1(expected[(y * width) + x]));
                } else {
                    long[] predictions = this.newPredictions(width, height);
                    this.kernels.scaled(source, position, SOURCE_STRIDE * this.bytes, filterX, fractionX, stepX, filterY, fractionY, stepY, width, height, null, 0, 0, predictions);
                    this.checkPredictions(expected, predictions, width, height);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void warpedAreasAreExact(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.checkWarped(2000);
    }

    void checkWarped(int rounds) {
        WarpModel model = new WarpModel();
        for (int round = 0; round < rounds; round++) {
            int fractionX = this.random.nextInt(65536);
            int fractionY = this.random.nextInt(65536);
            // Without shears, all pixels have the same filter. That's how the extreme pixels reach the largest sums.
            boolean still = this.random.nextBoolean();
            do {
                model.alpha = still ? 0 : ((this.random.nextInt(512) - 256) << 6);
                model.beta = still ? 0 : ((this.random.nextInt(512) - 256) << 6);
                model.gamma = still ? 0 : ((this.random.nextInt(512) - 256) << 6);
                model.delta = still ? 0 : ((this.random.nextInt(512) - 256) << 6);
            } while ((((4 * Math.abs(model.alpha)) + (7 * Math.abs(model.beta))) >= 65536) || (((4 * Math.abs(model.gamma)) + (4 * Math.abs(model.delta))) >= 65536));
            int center = SOURCE_START + (8 * SOURCE_STRIDE) + 8;
            if (this.random.nextInt(4) == 0) {
                this.fillRandomly(center - (8 * SOURCE_STRIDE) - 8, 17, 17);
            } else {
                int filterX = (((fractionX + 512) >> 10) + 64) * 8;
                int filterY = (((fractionY + 512) >> 10) + 64) * 8;
                int shiftX = this.random.nextInt(8);
                int shiftY = this.random.nextInt(8);
                boolean lowest = this.random.nextBoolean();
                for (int i = 0; i < (17 * 17); i++) {
                    boolean positive = (PackedFilters.WARP_COEFFICIENTS[filterX + ((i + shiftX) % 17 % 8)] > 0) == (PackedFilters.WARP_COEFFICIENTS[filterY + (((i / 17) + shiftY) % 8)] > 0);
                    this.setPixel(center - (8 * SOURCE_STRIDE) - 8 + ((i / 17) * SOURCE_STRIDE) + (i % 17), (positive != lowest) ? this.maximum() : 0);
                }
            }
            int height = (this.random.nextInt(4) == 0) ? (1 + this.random.nextInt(8)) : 8;
            int startX = fractionX - (4 * model.alpha) - (7 * model.beta);
            int startY = fractionY - (4 * model.gamma) - (4 * model.delta);
            byte[] source = this.readableSource(center - (7 * SOURCE_STRIDE) - 7, 15, height + 7);
            int[] expected = this.reference.warp(this.pixels, center, SOURCE_STRIDE, fractionX, fractionY, model, false);
            this.clearTarget();
            this.kernels.warped(model, source, SOURCE_PADDING, SOURCE_STRIDE * this.bytes, startX, startY, height, this.target, TARGET_START, TARGET_STRIDE, null, 0, 0, 8, height);
            this.checkTarget(8, height, true, (x, y) -> this.reference.clip1(expected[(y * 8) + x]));
            // One of the areas of a larger block
            int column = 8 * this.random.nextInt(4);
            int row = 8 * this.random.nextInt(4);
            int[] prediction = this.reference.warp(this.pixels, center, SOURCE_STRIDE, fractionX, fractionY, model, true);
            long[] predictions = this.newPredictions(32, row + height);
            this.kernels.warped(model, source, SOURCE_PADDING, SOURCE_STRIDE * this.bytes, startX, startY, height, null, 0, 0, predictions, column, row, 32, row + height);
            for (int i = 0; i < (8 * height); i++) {
                if (prediction[i] != this.getPrediction(predictions, column + (i & 7), row + (i >> 3), 32, row + height)) assertEquals(prediction[i], this.getPrediction(predictions, column + (i & 7), row + (i >> 3), 32, row + height), "Pixel " + i);
            }
        }
    }

    // Mixing two predictions

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void compoundBlocksAreExact(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.checkCompound(250);
    }

    void checkCompound(int rounds) {
        for (int round = 0; round < rounds; round++) {
            // The control code never uses fewer than 8 bytes per row for these
            int width = Math.max(8 / this.bytes, WIDTHS[this.random.nextInt((round < 20) ? WIDTHS.length : 4)]);
            int height = 1 + this.random.nextInt((round < 20) ? 128 : 16);
            int[] first = this.randomPredictions(width, height);
            int[] second = this.random.nextBoolean() ? this.randomPredictions(width, height) : this.similarPredictions(first);
            long[] packedFirst = this.pack(first, width, height);
            long[] packedSecond = this.pack(second, width, height);
            this.clearTarget();
            this.kernels.average(packedFirst, packedSecond, this.target, TARGET_START, TARGET_STRIDE, width, height);
            this.checkTarget(width, height, true, (x, y) -> this.reference.average(first[(y * width) + x], second[(y * width) + x]));
            int weight = this.random.nextInt(17);
            this.clearTarget();
            this.kernels.weighted(packedFirst, packedSecond, weight, this.target, TARGET_START, TARGET_STRIDE, width, height);
            this.checkTarget(width, height, true, (x, y) -> this.reference.weighted(first[(y * width) + x], second[(y * width) + x], weight));
            int maskStride = width + this.random.nextInt(5);
            byte[] mask = this.randomMask((maskStride * height) + 8);
            this.clearTarget();
            this.kernels.masked(packedFirst, packedSecond, mask, maskStride, this.target, TARGET_START, TARGET_STRIDE, width, height);
            this.checkTarget(width, height, true, (x, y) -> this.reference.masked(first[(y * width) + x], second[(y * width) + x], mask[(y * maskStride) + x]));
            if (width >= 8) {
                boolean inverse = this.random.nextBoolean();
                byte[] weights = new byte[(maskStride * height) + 8];
                this.kernels.createDifferenceMask(packedFirst, packedSecond, inverse, weights, maskStride, width, height);
                for (int i = 0; i < (width * height); i++) {
                    int expected = this.reference.differenceWeight(first[i], second[i], inverse);
                    if (expected != weights[((i / width) * maskStride) + (i % width)]) assertEquals(expected, weights[((i / width) * maskStride) + (i % width)], "Weight for " + first[i] + " and " + second[i]);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void wholePixelsGetAveraged(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.fillRandomly();
        for (int width : WIDTHS) {
            int height = 1 + this.random.nextInt(128);
            int second = SOURCE_START + 3 + (2 * SOURCE_STRIDE);
            this.clearTarget();
            this.kernels.averagePixels(this.readableSource(SOURCE_START, width, height), SOURCE_PADDING, SOURCE_STRIDE * this.bytes, this.readableSource(second, width, height), SOURCE_PADDING, SOURCE_STRIDE * this.bytes, this.target, TARGET_START, TARGET_STRIDE, width, height);
            this.checkTarget(width, height, true, (x, y) -> InterReference.round2(this.pixels[SOURCE_START + (y * SOURCE_STRIDE) + x] + this.pixels[second + (y * SOURCE_STRIDE) + x], 1));
        }
    }

    // Blending pixels

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void secondPredictionsGetBlendedIntoTheBlock(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.checkBlending(500);
    }

    void checkBlending(int rounds) {
        for (int round = 0; round < rounds; round++) {
            int width = WIDTHS[this.random.nextInt(5)];
            int height = 1 + this.random.nextInt(32);
            int[] block = new int[width * height];
            int second = SOURCE_START;
            this.fillRandomly(second, width, height);
            int kind = this.random.nextInt(5);
            this.clearTarget();
            for (int i = 0; i < block.length; i++) {
                block[i] = this.randomPixel(kind);
                this.store(this.target, TARGET_START + ((i / width) * TARGET_STRIDE) + ((i % width) * this.bytes), block[i]);
            }
            byte[] before = this.target.clone();
            byte[] secondPixels = Arrays.copyOfRange(this.source, second * this.bytes, this.source.length);
            int maskStride = this.random.nextBoolean() ? 0 : width;
            byte[] mask = this.randomMask((width * height) + 8);
            this.kernels.blend(this.target, TARGET_START, TARGET_STRIDE, secondPixels, SOURCE_STRIDE * this.bytes, mask, maskStride, width, height);
            this.checkTarget(width, height, false, (x, y) -> InterReference.blend(block[(y * width) + x], this.pixels[second + (y * SOURCE_STRIDE) + x], mask[(y * maskStride) + x]));
            System.arraycopy(before, 0, this.target, 0, before.length);
            this.kernels.blendRows(this.target, TARGET_START, TARGET_STRIDE, secondPixels, SOURCE_STRIDE * this.bytes, mask, width, height);
            this.checkTarget(width, height, false, (x, y) -> InterReference.blend(block[(y * width) + x], this.pixels[second + (y * SOURCE_STRIDE) + x], mask[y]));
        }
    }

    // Pixels

    private int maximum() {
        return (1 << this.bitDepth) - 1;
    }

    private void store(byte[] array, int index, int pixel) {
        array[index] = (byte) pixel;
        if (this.bytes == 2) array[index + 1] = (byte) (pixel >> 8);
    }

    private void setPixel(int index, int pixel) {
        this.pixels[index] = pixel;
        this.store(this.source, index * this.bytes, pixel);
    }

    /** Pixels from the whole range, only the lowest and highest ones, or all of them close to the lowest, the highest or a medium value. */
    private int randomPixel(int kind) {
        return switch (kind) {
            case 0 -> this.random.nextInt(this.maximum() + 1);
            case 1 -> this.random.nextBoolean() ? this.maximum() : 0;
            case 2 -> this.random.nextInt(4);
            case 3 -> this.maximum() - this.random.nextInt(4);
            default -> (this.maximum() >> 1) + this.random.nextInt(16);
        };
    }

    private void fillRandomly() {
        this.fillRandomly(0, SOURCE_STRIDE, SOURCE_ROWS);
    }

    private void fillRandomly(int start, int width, int height) {
        int kind = this.random.nextInt(5);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) this.setPixel(start + (y * SOURCE_STRIDE) + x, this.randomPixel(kind));
        }
    }

    /**
     * A copy of the source that ends 8 bytes in front of and behind the pixels that a kernel may read, so everything else throws an exception. The first pixel is at {@link #SOURCE_PADDING}.
     *
     * @param start Index of the first pixel in {@link #pixels}.
     */
    private byte[] readableSource(int start, int width, int height) {
        int first = (start * this.bytes) - SOURCE_PADDING;
        return Arrays.copyOfRange(this.source, first, first + ((((height - 1) * SOURCE_STRIDE) + width) * this.bytes) + (2 * SOURCE_PADDING));
    }

    private byte[] randomMask(int length) {
        byte[] mask = new byte[length];
        boolean extreme = this.random.nextBoolean();
        for (int i = 0; i < length; i++) mask[i] = (byte) (extreme ? (64 * this.random.nextInt(2)) : this.random.nextInt(65));
        return mask;
    }

    private void clearTarget() {
        Arrays.fill(this.target, UNTOUCHED);
    }

    /**
     * Checks the pixels of the block, and that nothing around it got changed.
     *
     * @param overhang If the kernel may write at least 8 bytes per row, even if the block is narrower than that.
     */
    private void checkTarget(int width, int height, boolean overhang, Pixels expected) {
        int rowBytes = overhang ? Math.max(8, width * this.bytes) : (width * this.bytes);
        for (int row = -2; row < (height + 2); row++) {
            int start = TARGET_START + (row * TARGET_STRIDE);
            boolean inside = (row >= 0) && (row < height);
            for (int i = -24; i < (TARGET_STRIDE - 24); i++) {
                if (inside && (i >= 0) && (i < rowBytes)) continue;
                if (((start + i) < this.target.length) && (this.target[start + i] != UNTOUCHED)) assertEquals(UNTOUCHED, this.target[start + i], "Byte " + i + " of row " + row + " is outside of the block");
            }
            if (!inside) continue;
            for (int x = 0; x < width; x++) {
                int index = start + (x * this.bytes);
                int actual = (this.bytes == 1) ? (this.target[index] & 255) : ((this.target[index] & 255) | ((this.target[index + 1] & 255) << 8));
                int pixel = expected.get(x, row);
                if (pixel != actual) assertEquals(pixel, actual, "Pixel " + x + ", " + row + " of a block with " + width + "x" + height + " pixels");
            }
        }
    }

    // Predictions, in the format of PixelLanes and ShortPixelLanes

    /** Only as large as this block needs it, so an exception shows if a kernel writes behind its end. */
    private long[] newPredictions(int width, int height) {
        if ((this.bytes == 2) && ShortPixelLanes.isLarge(width, height)) return new long[ShortPixelLanes.rowStep(width, height) * height];
        return new long[((width + 7) >> 3) * 2 * height];
    }

    private int laneIndex(int x, int y, int width, int height) {
        if (this.bytes == 1) return ((x >> 3) * 2 * height) + (2 * y) + (x & 1);
        return ((x >> 2) * ShortPixelLanes.stripStep(width, height)) + (y * ShortPixelLanes.rowStep(width, height));
    }

    private int laneShift(int x) {
        return 16 * ((this.bytes == 1) ? ((x & 7) >> 1) : (x & 3));
    }

    private int bias() {
        return (this.bytes == 1) ? 8192 : ShortPixelLanes.PREDICTION_BIAS;
    }

    private int getPrediction(long[] predictions, int x, int y, int width, int height) {
        return ((int) (predictions[this.laneIndex(x, y, width, height)] >>> this.laneShift(x)) & 0xFFFF) - this.bias();
    }

    private long[] pack(int[] values, int width, int height) {
        long[] predictions = this.newPredictions(width, height);
        for (int i = 0; i < values.length; i++) {
            int x = i % width;
            predictions[this.laneIndex(x, i / width, width, height)] |= (long) (values[i] + this.bias()) << this.laneShift(x);
        }
        return predictions;
    }

    private void checkPredictions(int[] expected, long[] predictions, int width, int height) {
        for (int i = 0; i < expected.length; i++) {
            int actual = this.getPrediction(predictions, i % width, i / width, width, height);
            if (expected[i] != actual) assertEquals(expected[i], actual, "Prediction " + (i % width) + ", " + (i / width) + " of a block with " + width + "x" + height + " pixels");
        }
    }

    /** Predictions from the whole range that both filters together can reach, only the lowest and highest ones, or values around the one of a pixel. */
    private int[] randomPredictions(int width, int height) {
        int lowest = (this.bitDepth == 8) ? -5132 : ((this.bitDepth == 10) ? -20588 : -20602);
        int highest = (this.bitDepth == 8) ? 9212 : ((this.bitDepth == 10) ? 36956 : 36983);
        int[] values = new int[width * height];
        int kind = this.random.nextInt(3);
        for (int i = 0; i < values.length; i++) {
            values[i] = switch (kind) {
                case 0 -> lowest + this.random.nextInt(highest - lowest + 1);
                case 1 -> this.random.nextBoolean() ? highest : lowest;
                default -> (this.randomPixel(0) << this.reference.interPostRound) + this.random.nextInt(33) - 16;
            };
        }
        return values;
    }

    /**
     * Predictions that are close to others. Difference masks have the same weight for all of them, up to a certain difference. Some of these predictions are right below or above it.
     */
    private int[] similarPredictions(int[] others) {
        int shift = (this.bitDepth - 8) + this.reference.interPostRound;
        int limit = (16 << shift) - (1 << (shift - 1));
        int[] values = others.clone();
        for (int i = 0; i < values.length; i++) {
            int difference = (this.random.nextInt(8) == 0) ? (limit - 1 + this.random.nextInt(2)) : this.random.nextInt(limit);
            // Values close to the end of the range only have space on the other side
            values[i] += ((values[i] > 0) ? -difference : difference);
        }
        return values;
    }

    private interface Pixels {

        int get(int x, int y);

    }

}
