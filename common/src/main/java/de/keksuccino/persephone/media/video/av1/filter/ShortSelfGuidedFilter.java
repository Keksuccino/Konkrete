package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.video.av1.filter.ShortSelfGuidedWeights.MARGIN;

/**
 * The self-guided filter of loop restoration (sections 7.17.2 and 7.17.3 of the specification) for video with 10 and 12 bits. {@link SelfGuidedFilter} explains how the filter works and what z, A and B are.
 * {@link ShortSelfGuidedWeights} calculates A and B, and this class does everything after that.<br><br>
 *
 * The sums need more bits than with 8-bit video, so they can't share one int per pixel. Instead, the pixels and their sums are "pairs": ints with the 16-bit values of two neighbor pixels, the left one in the lower
 * half. The pixels 0 and 1 of the unit are pair 2, so there is room for the pixels on the left. Values that need more than 16 bits are in two arrays, one for the left ("even") and one for the right ("odd") pixels
 * of all pairs.<br><br>
 *
 * It's split into many small loops over whole rows, because HotSpot turns those into vector instructions. That only works with these rules, and breaking any of them makes a loop several times slower:
 * <ul>
 *     <li>All values that a loop reads and writes are ints.</li>
 *     <li>A loop can only read the neighbors of a value if the array that it writes to has another type. That's why everything that needs its neighbors is in a byte array, and the loops read ints at any
 *     position of it. Each of these positions is a parameter of its own. Otherwise, HotSpot notices that the next round reads the same values, and doesn't vectorize the loop.</li>
 *     <li>A loop uses at most seven arrays.</li>
 * </ul>
 */
final class ShortSelfGuidedFilter {

    /** Number of pairs in all arrays. */
    static final int ROW_SIZE = (RestorationRows.MAX_WIDTH / 2) + 16;
    /** The pair with the first pixel of the unit. */
    private static final int FIRST_PAIR = 2;
    private static final int LOW = 0xFFFF;

    /** The largest value of a pixel. */
    private final int maxValue;
    private final ShortSelfGuidedWeights weights;

    private final byte[] pixels = new byte[RestorationRows.rowSize(1)];
    /** The rows y - 1 to y + 3 of the source as pairs, if y is the next row that gets written, and the squares of their pixels. */
    private final int[][] source = new int[5][ROW_SIZE];
    private final int[][] squaresEven = new int[5][ROW_SIZE];
    private final int[][] squaresOdd = new int[5][ROW_SIZE];

    // Sums of A and B of 3 neighbors with their weights. The ones of A are pairs with 256 - A.
    /** Rows y - 1 to y + 2 of the 3x3 filter with the factors 3, 4, 3, which they have for the pixels in the row above and below. */
    private final int[][] outerStrengths3 = new int[4][ROW_SIZE];
    private final int[][] outerEven3 = new int[4][ROW_SIZE];
    private final int[][] outerOdd3 = new int[4][ROW_SIZE];
    /** The same with the factors 4, 4, 4 for the pixels in the same row. */
    private final int[][] middleStrengths3 = new int[4][ROW_SIZE];
    private final int[][] middleEven3 = new int[4][ROW_SIZE];
    private final int[][] middleOdd3 = new int[4][ROW_SIZE];
    /** Rows y - 1 and y + 1 of the 5x5 filter with the factors 5, 6, 5. */
    private final int[][] strengths5 = new int[2][ROW_SIZE];
    private final int[][] even5 = new int[2][ROW_SIZE];
    private final int[][] odd5 = new int[2][ROW_SIZE];

    /** The sum of all 256 - A around the pixels, as pairs. */
    private final int[] strengthSums = new int[ROW_SIZE];
    // The differences between the pixels and the results of both box filters, in 1/16
    private final int[] differencesEven3 = new int[ROW_SIZE];
    private final int[] differencesOdd3 = new int[ROW_SIZE];
    private final int[] differencesEven5 = new int[ROW_SIZE];
    private final int[] differencesOdd5 = new int[ROW_SIZE];
    // The sum of both, multiplied with their weights
    private final int[] mixedEven = new int[ROW_SIZE];
    private final int[] mixedOdd = new int[ROW_SIZE];

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortSelfGuidedFilter(int bitDepth) {
        this.maxValue = (1 << bitDepth) - 1;
        this.weights = new ShortSelfGuidedWeights(bitDepth);
    }

    /**
     * Filters the current unit of {@code rows} directly in the picture. The parameters are the ones of {@link RestorationKernels#selfGuided}.
     */
    void filter(@NotNull RestorationRows rows, int set, int xqd0, int xqd1) {
        int scale5 = SelfGuidedFilter.SCALE_5X5[set];
        int scale3 = SelfGuidedFilter.SCALE_3X3[set];
        int factor5 = (scale5 == 0) ? 0 : xqd0;
        int factor3 = (scale3 == 0) ? 0 : (128 - xqd0 - xqd1);
        boolean use5 = factor5 != 0;
        boolean use3 = factor3 != 0;
        if (!use5 && !use3) return;

        // One pair more than the unit on both sides, for A and B of the neighbors, and one more on the left because of the 4 pixels in front of the unit
        int pairs = ((rows.width + 1) >> 1) + FIRST_PAIR + 2;
        for (int i = 0; i < 5; i++) this.loadRow(rows, i - 3, i, pairs);
        if (use5) this.calculateRow5(scale5, pairs);
        if (use3) this.calculateRows3(scale3, pairs);
        // The 5x5 filter only needs A and B of odd rows, so this always goes on by two rows
        for (int y = 0; y < rows.height; y += 2) {
            rotate(this.source, 2);
            rotate(this.squaresEven, 2);
            rotate(this.squaresOdd, 2);
            this.loadRow(rows, y + 2, 3, pairs);
            this.loadRow(rows, y + 3, 4, pairs);
            if (use5) this.calculateRow5(scale5, pairs);
            if (use3) this.calculateRows3(scale3, pairs);

            int[] row = this.source[1];
            if (use5) {
                add(this.strengths5[0], this.strengths5[1], this.strengthSums, pairs);
                subtractEven5(this.even5[0], this.even5[1], this.strengthSums, row, this.differencesEven5, pairs);
                subtractOdd5(this.odd5[0], this.odd5[1], this.strengthSums, row, this.differencesOdd5, pairs);
            }
            if (use3) this.calculateDifferences3(0, row, pairs);
            this.writeRow(rows, y, row, factor5, factor3, pairs);

            if ((y + 1) == rows.height) return;
            row = this.source[2];
            if (use5) subtractSingle5(this.even5[1], this.odd5[1], this.strengths5[1], row, this.differencesEven5, this.differencesOdd5, pairs);
            if (use3) this.calculateDifferences3(1, row, pairs);
            this.writeRow(rows, y + 1, row, factor5, factor3, pairs);
        }
    }

    private static void rotate(int[][] rows, int count) {
        for (int i = 0; i < count; i++) {
            int[] first = rows[0];
            System.arraycopy(rows, 1, rows, 0, rows.length - 1);
            rows[rows.length - 1] = first;
        }
    }

    // Loading

    private void loadRow(RestorationRows rows, int row, int index, int pairs) {
        rows.load(row, this.pixels);
        // The columns of the last boxes reach into the next pair, and those of the weights one pair further
        int count = pairs + 2;
        load(this.pixels, RestorationRows.PADDING - (FIRST_PAIR * 4), this.source[index], count);
        square(this.source[index], this.squaresEven[index], this.squaresOdd[index], count);
    }

    private static void load(byte[] pixels, int position, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            target[i] = (int) INTS.get(pixels, position + (i << 2));
        }
    }

    private static void square(int[] source, int[] even, int[] odd, int count) {
        for (int i = 0; i < count; i++) {
            int left = source[i] & LOW;
            int right = source[i] >>> 16;
            even[i] = left * left;
            odd[i] = right * right;
        }
    }

    // A and B with the weights of the pixels around them

    /** Calculates A and B of the row y + 1 for the 5x5 filter. */
    private void calculateRow5(int scale, int pairs) {
        rotate(this.strengths5, 1);
        rotate(this.even5, 1);
        rotate(this.odd5, 1);
        ShortSelfGuidedWeights weights = this.weights;
        weights.calculate5(this.source, this.squaresEven, this.squaresOdd, scale, pairs);
        weigh5(weights.strengths, MARGIN - 2, MARGIN, MARGIN + 2, this.strengths5[1], pairs);
        weigh5(weights.averagesEven, weights.averagesOdd, MARGIN - 4, MARGIN, MARGIN + 4, this.even5[1], this.odd5[1], pairs);
    }

    /** Calculates A and B of the rows y + 1 and y + 2 for the 3x3 filter. */
    private void calculateRows3(int scale, int pairs) {
        rotate(this.outerStrengths3, 2);
        rotate(this.outerEven3, 2);
        rotate(this.outerOdd3, 2);
        rotate(this.middleStrengths3, 2);
        rotate(this.middleEven3, 2);
        rotate(this.middleOdd3, 2);
        ShortSelfGuidedWeights weights = this.weights;
        for (int i = 2; i < 4; i++) {
            weights.calculate3(this.source, this.squaresEven, this.squaresOdd, i - 1, scale, pairs);
            weigh3(weights.strengths, MARGIN - 2, MARGIN, MARGIN + 2, this.outerStrengths3[i], this.middleStrengths3[i], pairs);
            // The neighbors of a left pixel are the right pixels of the pair before and of its own pair. For a right pixel, it's the left pixels of its own pair and of the one after it
            weigh3(weights.averagesEven, weights.averagesOdd, MARGIN - 4, MARGIN, this.outerEven3[i], this.middleEven3[i], pairs);
            weigh3(weights.averagesOdd, weights.averagesEven, MARGIN + 4, MARGIN, this.outerOdd3[i], this.middleOdd3[i], pairs);
        }
    }

    /** Adds up 3 neighbors with the factors 5, 6, 5. An offset of 2 bytes is one pixel. */
    private static void weigh5(byte[] pairs, int before, int current, int after, int[] target, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int middle = (int) INTS.get(pairs, current + j);
            int sum = (int) INTS.get(pairs, before + j) + middle + (int) INTS.get(pairs, after + j);
            target[i] = (sum * 5) + middle;
        }
    }

    /** The same for even and odd arrays. The offsets are the ones of the pair before, the current one and the one after it. */
    private static void weigh5(byte[] even, byte[] odd, int before, int current, int after, int[] targetEven, int[] targetOdd, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int left = (int) INTS.get(even, current + j);
            int right = (int) INTS.get(odd, current + j);
            targetEven[i] = (((int) INTS.get(odd, before + j) + left + right) * 5) + left;
            targetOdd[i] = ((left + right + (int) INTS.get(even, after + j)) * 5) + right;
        }
    }

    /** Adds up 3 neighbors with the factors 3, 4, 3 for the outer rows, and with 4, 4, 4 for the middle row. */
    private static void weigh3(byte[] pairs, int before, int current, int after, int[] outer, int[] middle, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int center = (int) INTS.get(pairs, current + j);
            int sum = (int) INTS.get(pairs, before + j) + center + (int) INTS.get(pairs, after + j);
            outer[i] = (sum * 3) + center;
            middle[i] = sum << 2;
        }
    }

    /**
     * The same for an even or an odd array.
     *
     * @param values The array of the pixels themselves.
     * @param neighbors The array of the pixels on both sides of them.
     * @param otherPair Offset of the neighbor that isn't in the same pair.
     */
    private static void weigh3(byte[] values, byte[] neighbors, int otherPair, int current, int[] outer, int[] middle, int count) {
        for (int i = 0; i < count; i++) {
            int j = i << 2;
            int center = (int) INTS.get(values, current + j);
            int sum = center + (int) INTS.get(neighbors, current + j) + (int) INTS.get(neighbors, otherPair + j);
            outer[i] = (sum * 3) + center;
            middle[i] = sum << 2;
        }
    }

    // The differences between the pixels and the results of the box filters

    /**
     * Calculates the differences for a row with the 3x3 filter ({@code flt1 - u} of the specification).
     *
     * @param above Index of the row above the filtered one in the arrays of the 3x3 filter.
     */
    private void calculateDifferences3(int above, int[] source, int pairs) {
        add(this.outerStrengths3[above], this.middleStrengths3[above + 1], this.outerStrengths3[above + 2], this.strengthSums, pairs);
        subtractEven3(this.outerEven3[above], this.middleEven3[above + 1], this.outerEven3[above + 2], this.strengthSums, source, this.differencesEven3, pairs);
        subtractOdd3(this.outerOdd3[above], this.middleOdd3[above + 1], this.outerOdd3[above + 2], this.strengthSums, source, this.differencesOdd3, pairs);
    }

    private static void add(int[] r0, int[] r1, int[] sums, int count) {
        for (int i = 0; i < count; i++) {
            sums[i] = r0[i] + r1[i];
        }
    }

    private static void add(int[] r0, int[] r1, int[] r2, int[] sums, int count) {
        for (int i = 0; i < count; i++) {
            sums[i] = r0[i] + r1[i] + r2[i];
        }
    }

    private static void subtractEven3(int[] b0, int[] b1, int[] b2, int[] strengths, int[] source, int[] differences, int count) {
        for (int i = 0; i < count; i++) {
            differences[i] = (b0[i] + b1[i] + b2[i] - ((strengths[i] & LOW) * (source[i] & LOW)) + 256) >> 9;
        }
    }

    private static void subtractOdd3(int[] b0, int[] b1, int[] b2, int[] strengths, int[] source, int[] differences, int count) {
        for (int i = 0; i < count; i++) {
            differences[i] = (b0[i] + b1[i] + b2[i] - ((strengths[i] >>> 16) * (source[i] >>> 16)) + 256) >> 9;
        }
    }

    // An even row with the 5x5 filter ({@code flt0 - u} of the specification). It uses A and B of the rows above and below it

    private static void subtractEven5(int[] b0, int[] b1, int[] strengths, int[] source, int[] differences, int count) {
        for (int i = 0; i < count; i++) {
            differences[i] = (b0[i] + b1[i] - ((strengths[i] & LOW) * (source[i] & LOW)) + 256) >> 9;
        }
    }

    private static void subtractOdd5(int[] b0, int[] b1, int[] strengths, int[] source, int[] differences, int count) {
        for (int i = 0; i < count; i++) {
            differences[i] = (b0[i] + b1[i] - ((strengths[i] >>> 16) * (source[i] >>> 16)) + 256) >> 9;
        }
    }

    /** An odd row with the 5x5 filter. It only uses A and B of its own row. */
    private static void subtractSingle5(int[] even, int[] odd, int[] strengths, int[] source, int[] differencesEven, int[] differencesOdd, int count) {
        for (int i = 0; i < count; i++) {
            differencesEven[i] = (even[i] - ((strengths[i] & LOW) * (source[i] & LOW)) + 128) >> 8;
            differencesOdd[i] = (odd[i] - ((strengths[i] >>> 16) * (source[i] >>> 16)) + 128) >> 8;
        }
    }

    // Writing

    private void writeRow(RestorationRows rows, int row, int[] source, int factor5, int factor3, int pairs) {
        int[] even = this.mixedEven;
        int[] odd = this.mixedOdd;
        int factor = 1;
        if (factor3 == 0) {
            even = this.differencesEven5;
            odd = this.differencesOdd5;
            factor = factor5;
        } else if (factor5 == 0) {
            even = this.differencesEven3;
            odd = this.differencesOdd3;
            factor = factor3;
        } else {
            mix(this.differencesEven5, this.differencesEven3, even, pairs, factor5, factor3);
            mix(this.differencesOdd5, this.differencesOdd3, odd, pairs, factor5, factor3);
        }
        int position = rows.offset + (row * rows.stride);
        blend(even, odd, source, rows.picture, position - (FIRST_PAIR * 4), pairs - 2, factor, this.maxValue);
    }

    private static void mix(int[] differences5, int[] differences3, int[] target, int count, int factor5, int factor3) {
        for (int i = 0; i < count; i++) {
            target[i] = (differences5[i] * factor5) + (differences3[i] * factor3);
        }
    }

    /**
     * Adds the filtered differences to the pixels and writes them. With an odd width, it writes one pixel more.
     *
     * @param position Index of pair 0 in the target. The first one that gets written is {@link #FIRST_PAIR}.
     * @param maxValue The largest value of a pixel.
     */
    private static void blend(int[] differencesEven, int[] differencesOdd, int[] source, byte[] target, int position, int end, int factor, int maxValue) {
        for (int i = FIRST_PAIR; i < end; i++) {
            int even = (((differencesEven[i] * factor) + 1024) >> 11) + (source[i] & LOW);
            int odd = (((differencesOdd[i] * factor) + 1024) >> 11) + (source[i] >>> 16);
            INTS.set(target, position + (i << 2), Math.max(0, Math.min(maxValue, even)) | (Math.max(0, Math.min(maxValue, odd)) << 16));
        }
    }

}
