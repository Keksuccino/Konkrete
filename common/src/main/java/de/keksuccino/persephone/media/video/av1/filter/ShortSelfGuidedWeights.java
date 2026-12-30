package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;

/**
 * Calculates A and B of a box filter (section 7.17.3 of the specification) for one row of pixels. {@link SelfGuidedFilter} explains what they are, and {@link ShortSelfGuidedFilter} why the loops look like this.<br><br>
 *
 * A "pair" is an int with the values of two neighbor pixels, the one of the left pixel in the lower half. "Even" and "odd" arrays have a whole int per pixel, for the left and the right pixels of all pairs.
 */
final class ShortSelfGuidedWeights {

    /** 256 - a2 of the specification for every z. From 255 on, they are all 0. */
    private static final int[] STRENGTHS = new int[256];
    /** Index of the first pair in the byte arrays. Loops also read the pair before it. */
    static final int MARGIN = 8;
    private static final int LOW = 0xFFFF;

    /** How many bits a pixel has more than 8. */
    private final int extraBits;

    // The results for the last row. They are bytes, because the filter reads them at three different offsets
    /** 256 - A as pairs. */
    final byte[] strengths = createBytes();
    /** B of the left pixels of all pairs. */
    final byte[] averagesEven = createBytes();
    /** B of the right pixels of all pairs. */
    final byte[] averagesOdd = createBytes();

    // Sums of 3 or 5 pixels above each other, and of their squares
    private final byte[] columnSums = createBytes();
    private final byte[] columnSquaresEven = createBytes();
    private final byte[] columnSquaresOdd = createBytes();
    // The same for whole boxes
    private final int[] sums = new int[ShortSelfGuidedFilter.ROW_SIZE];
    private final int[] squaresEven = new int[ShortSelfGuidedFilter.ROW_SIZE];
    private final int[] squaresOdd = new int[ShortSelfGuidedFilter.ROW_SIZE];
    // Only for 12 bits: the sums of 25 pixels don't fit into pairs then
    private final byte[] columnSumsEven;
    private final byte[] columnSumsOdd;
    private final int[] sumsEven;
    private final int[] sumsOdd;

    private final int[] zEven = new int[ShortSelfGuidedFilter.ROW_SIZE];
    private final int[] zOdd = new int[ShortSelfGuidedFilter.ROW_SIZE];
    private final int[] strengthPairs = new int[ShortSelfGuidedFilter.ROW_SIZE];

    static {
        for (int z = 0; z < 255; z++) STRENGTHS[z] = 256 - ((z == 0) ? 1 : (((z << 8) + (z / 2)) / (z + 1)));
    }

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortSelfGuidedWeights(int bitDepth) {
        this.extraBits = bitDepth - 8;
        boolean wide = bitDepth == 12;
        this.columnSumsEven = wide ? createBytes() : null;
        this.columnSumsOdd = wide ? createBytes() : null;
        this.sumsEven = wide ? new int[ShortSelfGuidedFilter.ROW_SIZE] : null;
        this.sumsOdd = wide ? new int[ShortSelfGuidedFilter.ROW_SIZE] : null;
    }

    private static byte[] createBytes() {
        return new byte[(ShortSelfGuidedFilter.ROW_SIZE * 4) + (2 * MARGIN)];
    }

    /**
     * Calculates the results for a row with boxes of 5x5 pixels.
     *
     * @param pixels The pixels of 5 rows as pairs. The results are for the third one.
     * @param squaresEven The squares of the left pixels of all pairs in these rows.
     * @param squaresOdd The squares of the right pixels.
     * @param scale The variable s of the box filter process.
     * @param pairs Number of pairs of the results. The rows need one more.
     */
    void calculate5(int[][] pixels, int[][] squaresEven, int[][] squaresOdd, int scale, int pairs) {
        addRows(pixels[0], pixels[1], pixels[2], pixels[3], pixels[4], this.columnSums, pairs + 1);
        addRows(squaresEven[0], squaresEven[1], squaresEven[2], squaresEven[3], squaresEven[4], this.columnSquaresEven, pairs + 1);
        addRows(squaresOdd[0], squaresOdd[1], squaresOdd[2], squaresOdd[3], squaresOdd[4], this.columnSquaresOdd, pairs + 1);
        addColumns5(this.columnSquaresEven, this.columnSquaresOdd, MARGIN - 4, MARGIN, MARGIN + 4, this.squaresEven, this.squaresOdd, pairs);
        if (this.columnSumsEven == null) {
            addColumns5(this.columnSums, MARGIN - 4, MARGIN - 2, MARGIN, MARGIN + 2, MARGIN + 4, this.sums, pairs);
            this.calculateResults(25, scale, 164, pairs);
        } else {
            split(this.columnSums, this.columnSumsEven, this.columnSumsOdd, pairs + 1);
            addColumns5(this.columnSumsEven, this.columnSumsOdd, MARGIN - 4, MARGIN, MARGIN + 4, this.sumsEven, this.sumsOdd, pairs);
            this.calculateWideResults(25, scale, 164, pairs);
        }
    }

    /**
     * Calculates the results for a row with boxes of 3x3 pixels.
     *
     * @param first Index of the row above it in the arrays.
     */
    void calculate3(int[][] pixels, int[][] squaresEven, int[][] squaresOdd, int first, int scale, int pairs) {
        addRows(pixels[first], pixels[first + 1], pixels[first + 2], this.columnSums, pairs + 1);
        addRows(squaresEven[first], squaresEven[first + 1], squaresEven[first + 2], this.columnSquaresEven, pairs + 1);
        addRows(squaresOdd[first], squaresOdd[first + 1], squaresOdd[first + 2], this.columnSquaresOdd, pairs + 1);
        addColumns3(this.columnSquaresEven, this.columnSquaresOdd, MARGIN - 4, MARGIN, MARGIN + 4, this.squaresEven, this.squaresOdd, pairs);
        addColumns3(this.columnSums, MARGIN - 2, MARGIN, MARGIN + 2, this.sums, pairs);
        this.calculateResults(9, scale, 455, pairs);
    }

    private static void addRows(int[] r0, int[] r1, int[] r2, byte[] sums, int count) {
        for (int i = 0; i < count; i++) {
            INTS.set(sums, MARGIN + (i << 2), r0[i] + r1[i] + r2[i]);
        }
    }

    private static void addRows(int[] r0, int[] r1, int[] r2, int[] r3, int[] r4, byte[] sums, int count) {
        for (int i = 0; i < count; i++) {
            INTS.set(sums, MARGIN + (i << 2), r0[i] + r1[i] + r2[i] + r3[i] + r4[i]);
        }
    }

    // Sums of pairs. An offset of 2 bytes is one pixel

    private static void addColumns3(byte[] values, int p0, int p1, int p2, int[] sums, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            sums[i] = (int) INTS.get(values, p0 + j) + (int) INTS.get(values, p1 + j) + (int) INTS.get(values, p2 + j);
        }
    }

    private static void addColumns5(byte[] values, int p0, int p1, int p2, int p3, int p4, int[] sums, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            sums[i] = (int) INTS.get(values, p0 + j) + (int) INTS.get(values, p1 + j) + (int) INTS.get(values, p2 + j) + (int) INTS.get(values, p3 + j) + (int) INTS.get(values, p4 + j);
        }
    }

    // The same for even and odd arrays. The parameters are the offsets of the pair before, the current one and the one after it

    private static void addColumns3(byte[] even, byte[] odd, int before, int current, int after, int[] sumsEven, int[] sumsOdd, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int both = (int) INTS.get(even, current + j) + (int) INTS.get(odd, current + j);
            sumsEven[i] = both + (int) INTS.get(odd, before + j);
            sumsOdd[i] = both + (int) INTS.get(even, after + j);
        }
    }

    private static void addColumns5(byte[] even, byte[] odd, int before, int current, int after, int[] sumsEven, int[] sumsOdd, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int middle = (int) INTS.get(odd, before + j) + (int) INTS.get(even, current + j) + (int) INTS.get(odd, current + j) + (int) INTS.get(even, after + j);
            sumsEven[i] = middle + (int) INTS.get(even, before + j);
            sumsOdd[i] = middle + (int) INTS.get(odd, after + j);
        }
    }

    private static void split(byte[] pairs, byte[] even, byte[] odd, int count) {
        for (int i = 0; i < count; i++) {
            int pair = (int) INTS.get(pairs, MARGIN + (i << 2));
            INTS.set(even, MARGIN + (i << 2), pair & LOW);
            INTS.set(odd, MARGIN + (i << 2), pair >>> 16);
        }
    }

    /**
     * Calculates the results out of the sums of the boxes.
     *
     * @param n Number of pixels of a box.
     * @param oneOverN The variable oneOverN of the specification.
     */
    private void calculateResults(int n, int scale, int oneOverN, int pairs) {
        measure(this.sums, this.squaresEven, this.squaresOdd, this.zEven, this.zOdd, pairs, n, scale, this.extraBits, 1 << (this.extraBits - 1));
        lookUp(this.zEven, this.zOdd, this.strengths, this.strengthPairs, pairs);
        multiply(this.strengthPairs, this.sums, this.averagesEven, this.averagesOdd, pairs, oneOverN);
    }

    private void calculateWideResults(int n, int scale, int oneOverN, int pairs) {
        measureWide(this.sumsEven, this.sumsOdd, this.squaresEven, this.squaresOdd, this.zEven, this.zOdd, pairs, n, scale, this.extraBits, 1 << (this.extraBits - 1));
        lookUp(this.zEven, this.zOdd, this.strengths, this.strengthPairs, pairs);
        multiplyWide(this.strengthPairs, this.sumsEven, this.sumsOdd, this.averagesEven, this.averagesOdd, pairs, oneOverN);
    }

    private static void measure(int[] sums, int[] squaresEven, int[] squaresOdd, int[] zEven, int[] zOdd, int count, int n, int scale, int extraBits, int rounding) {
        for (int i = 0; i < count; i++) {
            zEven[i] = calculateZ(sums[i] & LOW, squaresEven[i], n, scale, extraBits, rounding);
            zOdd[i] = calculateZ(sums[i] >>> 16, squaresOdd[i], n, scale, extraBits, rounding);
        }
    }

    private static void measureWide(int[] sumsEven, int[] sumsOdd, int[] squaresEven, int[] squaresOdd, int[] zEven, int[] zOdd, int count, int n, int scale, int extraBits, int rounding) {
        for (int i = 0; i < count; i++) {
            zEven[i] = calculateZ(sumsEven[i], squaresEven[i], n, scale, extraBits, rounding);
            zOdd[i] = calculateZ(sumsOdd[i], squaresOdd[i], n, scale, extraBits, rounding);
        }
    }

    /**
     * Calculates z of the specification, and 255 for all larger ones, because they have the same strength. The product with the scale can be larger than 2^31, but it never needs more than 32 bits, so the
     * unsigned shift gets the right result out of the overflown {@code int}.
     *
     * @param rounding Half of {@code 1 << extraBits}.
     */
    private static int calculateZ(int sum, int squares, int n, int scale, int extraBits, int rounding) {
        int d = (sum + rounding) >> extraBits;
        // Rounds with 2 * extraBits. The half of it is 2 * rounding^2
        int a = (squares + (2 * rounding * rounding)) >> (2 * extraBits);
        return Math.min(((Math.max((a * n) - (d * d), 0) * scale) + (1 << 19)) >>> 20, 255);
    }

    /** Table lookups can't get vectorized, so this is the only loop that handles one pair after the other. */
    private static void lookUp(int[] zEven, int[] zOdd, byte[] strengths, int[] strengthPairs, int count) {
        int[] table = STRENGTHS;
        for (int i = 0; i < count; i++) {
            int pair = table[zEven[i] & 255] | (table[zOdd[i] & 255] << 16);
            strengthPairs[i] = pair;
            INTS.set(strengths, MARGIN + (i << 2), pair);
        }
    }

    /** Calculates B. The products are always below 2^32, so an unsigned shift is enough. */
    private static void multiply(int[] strengths, int[] sums, byte[] even, byte[] odd, int count, int oneOverN) {
        for (int i = 0; i < count; i++) {
            INTS.set(even, MARGIN + (i << 2), (((strengths[i] & LOW) * oneOverN * (sums[i] & LOW)) + 2048) >>> 12);
            INTS.set(odd, MARGIN + (i << 2), (((strengths[i] >>> 16) * oneOverN * (sums[i] >>> 16)) + 2048) >>> 12);
        }
    }

    private static void multiplyWide(int[] strengths, int[] sumsEven, int[] sumsOdd, byte[] even, byte[] odd, int count, int oneOverN) {
        for (int i = 0; i < count; i++) {
            INTS.set(even, MARGIN + (i << 2), (((strengths[i] & LOW) * oneOverN * sumsEven[i]) + 2048) >>> 12);
            INTS.set(odd, MARGIN + (i << 2), (((strengths[i] >>> 16) * oneOverN * sumsOdd[i]) + 2048) >>> 12);
        }
    }

}
