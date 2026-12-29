package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Compares the deblocking filters, which work with 8 pixels at once, with simple versions for single pixels that follow the specifications.
 */
class DeblockFilterTest {

    private static final int STRIDE = 80;
    private static final int SIZE = 64;
    private static final int ORIGIN = 8;
    private static final int ROUNDS = 4000;
    private static final int PIECES = 100_000;
    /** Differences next to the values where the filters go on with another way of calculating, because the numbers would leave their lanes. */
    private static final int[] DIFFERENCES = {0, 1, 2, 3, 13, 15, 16, 17, 24, 25, 38, 39, 40, 41, 42, 62, 63, 64, 123, 124, 125, 127, 128, 255};

    private final DeblockColumns columns = new DeblockColumns();
    private final DeblockRows rows = new DeblockRows();

    @Test
    void av1FiltersOfLuma() {
        this.compare(DeblockType.AV1_4, true);
        this.compare(DeblockType.WIDE_8, true);
        this.compare(DeblockType.AV1_14, true);
    }

    @Test
    void av1FilterOfChroma() {
        this.compare(DeblockType.AV1_6, true);
    }

    @Test
    void vp9Filters() {
        this.compare(DeblockType.NARROW, false);
        this.compare(DeblockType.WIDE_8, false);
        this.compare(DeblockType.VP9_16, false);
    }

    @Test
    void vp8FilterOfMacroblockEdges() {
        this.compare(DeblockType.VP8_MACROBLOCK, false);
    }

    /** Pixels at the limits of the number ranges, which pictures nearly never have. */
    @Test
    void numberRanges() {
        for (DeblockType type : DeblockType.values()) {
            this.compareLimits(type);
        }
    }

    private void compareLimits(DeblockType type) {
        Random random = new Random(type.name().hashCode());
        for (int round = 0; round < PIECES; round++) {
            int sharpness = Math.max(0, random.nextInt(12) - 4);
            int level = 1 + random.nextInt(63);
            int limit = getLimit(sharpness, level);
            // The edges inside of macroblocks have a lower limit, and the simple filter of VP8 doesn't look at the differences on the same side
            int edgeLimit = (2 * (level + (random.nextBoolean() ? 2 : 0))) + limit;
            int varianceLimit = random.nextInt(4);
            if ((type == DeblockType.AV1_4) && random.nextBoolean()) {
                limit = 255;
                varianceLimit = -1;
            }
            byte[] pixels = createPiece(random, limit);
            byte[] expected = pixels.clone();
            boolean vertical = random.nextBoolean();
            // The piece is a square of 16x16 pixels, and the edge goes through its center
            int position = vertical ? (4 * 16) + 8 : (8 * 16) + 4;
            if (vertical) transpose(pixels, expected);
            byte[] before = expected.clone();
            DeblockLimits limits = new DeblockLimits(limit, edgeLimit, varianceLimit);
            byte[] actual = expected.clone();
            if (vertical) this.columns.filter(actual, position, 16, 1, type, limits);
            else this.rows.filter(actual, position, 16, 1, type, limits);
            for (int i = 0; i < 8; i++) {
                filterPixel(type, expected, position + (i * (vertical ? 16 : 1)), vertical ? 1 : 16, limit, edgeLimit, varianceLimit);
            }
            assertArrayEquals(expected, actual, () -> type + ", " + Arrays.toString(before));
        }
    }

    /** 16 rows with 16 pixels. The 8 columns in the center are often similar, because some filters only run if none of them is special. */
    private static byte @NotNull [] createPiece(Random random, int limit) {
        byte[] pixels = new byte[256];
        int[] column = null;
        boolean similar = random.nextInt(4) != 0;
        for (int i = 0; i < 8; i++) {
            if ((column == null) || !similar || (random.nextInt(16) == 0)) column = createColumn(random, limit);
            for (int row = 0; row < 16; row++) {
                pixels[(row * 16) + 4 + i] = (byte) column[row];
            }
        }
        return pixels;
    }

    private static int[] createColumn(Random random, int limit) {
        int[] v = new int[16];
        v[7] = random.nextBoolean() ? (random.nextInt(8) * 34) + random.nextInt(18) : random.nextInt(256);
        v[8] = move(random, v[7], random.nextBoolean() ? random.nextInt(18) : DIFFERENCES[random.nextInt(DIFFERENCES.length)]);
        for (int side = 0; side < 2; side++) {
            int edge = 7 + side;
            int step = (side == 0) ? -1 : 1;
            int kind = random.nextInt(4);
            // All of them in the same direction is the worst case for the sums of the wide filters, and 3 is the largest difference without a high edge variance
            int offset = (random.nextInt(3) - 1) * ((kind == 3) ? 3 : 1);
            for (int i = 1; i < 8; i++) {
                int previous = v[edge + ((i - 1) * step)];
                int difference = (kind == 0) ? DIFFERENCES[random.nextInt(DIFFERENCES.length)] : Math.min(limit, 41) - random.nextInt(3);
                v[edge + (i * step)] = (kind >= 2) ? clampPixel(v[edge] + offset) : move(random, previous, Math.max(0, difference));
            }
        }
        return v;
    }

    /** Adds or subtracts a difference, whichever stays inside of the range of pixels. */
    private static int move(Random random, int value, int difference) {
        int moved = random.nextBoolean() ? value + difference : value - difference;
        if ((moved < 0) || (moved > 255)) moved = (2 * value) - moved;
        return clampPixel(moved);
    }

    private static void transpose(byte[] source, byte[] target) {
        for (int i = 0; i < 256; i++) {
            target[i] = source[((i & 15) << 4) | (i >> 4)];
        }
    }

    /**
     * @param halves If the two halves of a piece can have different levels, or only one of them gets filtered, like in AV1.
     */
    private void compare(DeblockType type, boolean halves) {
        Random random = new Random(type.name().hashCode());
        DeblockLimits combined = new DeblockLimits();
        int changedPictures = 0;
        for (int round = 0; round < ROUNDS; round++) {
            byte[] pixels = createPicture(random);
            byte[] before = pixels.clone();
            byte[] expected = pixels.clone();
            boolean vertical = random.nextBoolean();
            int sharpness = Math.max(0, random.nextInt(12) - 4);
            int level = 1 + random.nextInt(random.nextBoolean() ? 63 : 12);
            int second = halves ? random.nextInt(3) * random.nextInt(22) : level;
            int first = level;
            if (halves && random.nextBoolean()) {
                first = second;
                second = level;
            }
            DeblockLimits limits = DeblockLimits.get(DeblockLimits.getIndex(sharpness, first));
            if (first != second) {
                combined.combine(limits, DeblockLimits.get(DeblockLimits.getIndex(sharpness, second)));
                limits = combined;
            }
            int across = 8 + random.nextInt(SIZE - 16);
            int position = ORIGIN + (vertical ? across : (across * STRIDE));
            int count = SIZE / 8;
            if (vertical) this.columns.filter(pixels, position, STRIDE, count, type, limits);
            else this.rows.filter(pixels, position, STRIDE, count, type, limits);
            for (int i = 0; i < SIZE; i++) {
                int pixelLevel = ((i & 4) == 0) ? first : second;
                int limit = getLimit(sharpness, pixelLevel);
                if (pixelLevel != 0) filterPixel(type, expected, position + (i * (vertical ? STRIDE : 1)), vertical ? 1 : STRIDE, limit, (2 * (pixelLevel + 2)) + limit, pixelLevel >> 4);
            }
            assertArrayEquals(expected, pixels, () -> type + ", vertical " + vertical + ", sharpness " + sharpness);
            if (!Arrays.equals(before, pixels)) changedPictures++;
        }
        assertNotEquals(0, changedPictures);
    }

    /** Blocks with 8x8 pixels that are flat, smooth or noisy, with small and large steps between them. Everything around the picture is random, and nothing may change it. */
    private static byte @NotNull [] createPicture(Random random) {
        byte[] pixels = new byte[(ORIGIN * 2) + (STRIDE * SIZE)];
        random.nextBytes(pixels);
        int center = random.nextInt(256);
        int contrast = 1 << random.nextInt(8);
        for (int block = 0; block < 64; block++) {
            int base = center + random.nextInt(contrast) - (contrast / 2);
            int noise = 1 + (random.nextInt(3) * random.nextInt(1 << random.nextInt(6)));
            int slope = random.nextInt(5) - 2;
            for (int i = 0; i < 64; i++) {
                int x = i & 7;
                int y = i >> 3;
                int value = base + random.nextInt(noise) + ((slope * (x + y)) >> 2);
                pixels[ORIGIN + ((((block >> 3) * 8) + y) * STRIDE) + ((block & 7) * 8) + x] = (byte) Math.max(0, Math.min(255, value));
            }
        }
        return pixels;
    }

    /**
     * Filters a single pixel along the edge.
     *
     * @param q0 Position of the first pixel after the edge.
     * @param step Distance to the next pixel away from the edge.
     */
    private static void filterPixel(DeblockType type, byte[] pixels, int q0, int step, int limit, int edgeLimit, int varianceLimit) {
        // The pixels from p7 at 0 to p0 at 7, and from q0 at 8 to q7 at 15
        int[] v = new int[16];
        for (int i = 0; i < 16; i++) {
            v[i] = pixels[q0 + ((i - 8) * step)] & 0xFF;
        }
        int seen = (type == DeblockType.AV1_4) ? 2 : ((type == DeblockType.AV1_6) ? 3 : 4);
        for (int i = 1; i < seen; i++) {
            if ((Math.abs(v[7 - i] - v[8 - i]) > limit) || (Math.abs(v[8 + i] - v[7 + i]) > limit)) return;
        }
        if (((Math.abs(v[7] - v[8]) * 2) + (Math.abs(v[6] - v[9]) / 2)) > edgeLimit) return;
        boolean highVariance = (Math.abs(v[6] - v[7]) > varianceLimit) || (Math.abs(v[9] - v[8]) > varianceLimit);
        int[] result = v.clone();
        boolean wide = (type != DeblockType.AV1_4) && (type != DeblockType.NARROW) && (type != DeblockType.VP8_MACROBLOCK);
        if (wide && isFlat(v, 1, seen)) {
            int outer = (type == DeblockType.AV1_14) ? 7 : ((type == DeblockType.VP9_16) ? 8 : 0);
            if ((outer > 0) && isFlat(v, 4, outer)) average(v, result, outer - 1, 4, type == DeblockType.AV1_14);
            else average(v, result, seen - 1, 3, type == DeblockType.AV1_6);
        } else if ((type == DeblockType.VP8_MACROBLOCK) && !highVariance) {
            int filter = clampSigned(clampSigned(v[6] - v[9]) + (3 * (v[8] - v[7])));
            for (int i = 0; i < 3; i++) {
                int change = ((filter * (27 - (9 * i))) + 63) >> 7;
                result[7 - i] = clampPixel(v[7 - i] + change);
                result[8 + i] = clampPixel(v[8 + i] - change);
            }
        } else {
            boolean outerTaps = highVariance || (type == DeblockType.VP8_MACROBLOCK);
            int filter = clampSigned((outerTaps ? clampSigned(v[6] - v[9]) : 0) + (3 * (v[8] - v[7])));
            int filter1 = clampSigned(filter + 4) >> 3;
            result[8] = clampPixel(v[8] - filter1);
            result[7] = clampPixel(v[7] + (clampSigned(filter + 3) >> 3));
            if (!outerTaps) {
                result[9] = clampPixel(v[9] - ((filter1 + 1) >> 1));
                result[6] = clampPixel(v[6] + ((filter1 + 1) >> 1));
            }
        }
        for (int i = 0; i < 16; i++) {
            pixels[q0 + ((i - 8) * step)] = (byte) result[i];
        }
    }

    /** The limit of the differences between neighbor pixels on the same side of the edge (limit). */
    private static int getLimit(int sharpness, int level) {
        int limit = level >> ((sharpness > 4) ? 2 : ((sharpness > 0) ? 1 : 0));
        if (sharpness > 0) limit = Math.min(limit, 9 - sharpness);
        return Math.max(1, limit);
    }

    private static boolean isFlat(int[] v, int first, int end) {
        for (int i = first; i < end; i++) {
            if ((Math.abs(v[7 - i] - v[7]) > 1) || (Math.abs(v[8 + i] - v[8]) > 1)) return false;
        }
        return true;
    }

    /**
     * @param n Number of pixels that change on each side.
     * @param doubleNeighbors If not only the pixel itself counts twice, but also the two next to it.
     */
    private static void average(int[] v, int[] result, int n, int log2, boolean doubleNeighbors) {
        for (int i = 8 - n; i < (8 + n); i++) {
            int sum = 1 << (log2 - 1);
            for (int j = -n; j <= n; j++) {
                int weight = ((j == 0) || (doubleNeighbors && (Math.abs(j) == 1))) ? 2 : 1;
                sum += weight * v[Math.max(7 - n, Math.min(8 + n, i + j))];
            }
            result[i] = sum >> log2;
        }
    }

    private static int clampSigned(int value) {
        return Math.max(-128, Math.min(127, value));
    }

    private static int clampPixel(int value) {
        return Math.max(0, Math.min(255, value));
    }

}
