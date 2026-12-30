package de.keksuccino.persephone.media.video.vpx;

import java.util.Arrays;

/**
 * The filters for motion vectors that point between pixels (section 8.5.2.4 of the VP9 specification, section 18.3 of RFC 6386 for VP8).
 */
public final class SubpelFilters {

    // The first four are the values of interp_filter in VP9
    public static final int REGULAR = 0;
    public static final int SMOOTH = 1;
    public static final int SHARP = 2;
    public static final int BILINEAR = 3;
    /** The filter of VP8, with at most 6 coefficients. */
    public static final int SIX_TAP = 4;

    /**
     * 8 coefficients per filter, at {@link #index(int, int)}. The fourth coefficient belongs to the pixel at the whole-pixel position. The sum of every filter is 128, so a single
     * coefficient of 128 doesn't fit and is stored as -128. It's only there for whole pixels, which don't need a filter.
     */
    static final byte[] COEFFICIENTS = {
            // Regular
            0, 0, 0, -128, 0, 0, 0, 0, 0, 1, -5, 126, 8, -3, 1, 0,
            -1, 3, -10, 122, 18, -6, 2, 0, -1, 4, -13, 118, 27, -9, 3, -1,
            -1, 4, -16, 112, 37, -11, 4, -1, -1, 5, -18, 105, 48, -14, 4, -1,
            -1, 5, -19, 97, 58, -16, 5, -1, -1, 6, -19, 88, 68, -18, 5, -1,
            -1, 6, -19, 78, 78, -19, 6, -1, -1, 5, -18, 68, 88, -19, 6, -1,
            -1, 5, -16, 58, 97, -19, 5, -1, -1, 4, -14, 48, 105, -18, 5, -1,
            -1, 4, -11, 37, 112, -16, 4, -1, -1, 3, -9, 27, 118, -13, 4, -1,
            0, 2, -6, 18, 122, -10, 3, -1, 0, 1, -3, 8, 126, -5, 1, 0,
            // Smooth
            0, 0, 0, -128, 0, 0, 0, 0, -3, -1, 32, 64, 38, 1, -3, 0,
            -2, -2, 29, 63, 41, 2, -3, 0, -2, -2, 26, 63, 43, 4, -4, 0,
            -2, -3, 24, 62, 46, 5, -4, 0, -2, -3, 21, 60, 49, 7, -4, 0,
            -1, -4, 18, 59, 51, 9, -4, 0, -1, -4, 16, 57, 53, 12, -4, -1,
            -1, -4, 14, 55, 55, 14, -4, -1, -1, -4, 12, 53, 57, 16, -4, -1,
            0, -4, 9, 51, 59, 18, -4, -1, 0, -4, 7, 49, 60, 21, -3, -2,
            0, -4, 5, 46, 62, 24, -3, -2, 0, -4, 4, 43, 63, 26, -2, -2,
            0, -3, 2, 41, 63, 29, -2, -2, 0, -3, 1, 38, 64, 32, -1, -3,
            // Sharp
            0, 0, 0, -128, 0, 0, 0, 0, -1, 3, -7, 127, 8, -3, 1, 0,
            -2, 5, -13, 125, 17, -6, 3, -1, -3, 7, -17, 121, 27, -10, 5, -2,
            -4, 9, -20, 115, 37, -13, 6, -2, -4, 10, -23, 108, 48, -16, 8, -3,
            -4, 10, -24, 100, 59, -19, 9, -3, -4, 11, -24, 90, 70, -21, 10, -4,
            -4, 11, -23, 80, 80, -23, 11, -4, -4, 10, -21, 70, 90, -24, 11, -4,
            -3, 9, -19, 59, 100, -24, 10, -4, -3, 8, -16, 48, 108, -23, 10, -4,
            -2, 6, -13, 37, 115, -20, 9, -4, -2, 5, -10, 27, 121, -17, 7, -3,
            -1, 3, -6, 17, 125, -13, 5, -2, 0, 1, -3, 8, 127, -7, 3, -1,
            // Bilinear
            0, 0, 0, -128, 0, 0, 0, 0, 0, 0, 0, 120, 8, 0, 0, 0,
            0, 0, 0, 112, 16, 0, 0, 0, 0, 0, 0, 104, 24, 0, 0, 0,
            0, 0, 0, 96, 32, 0, 0, 0, 0, 0, 0, 88, 40, 0, 0, 0,
            0, 0, 0, 80, 48, 0, 0, 0, 0, 0, 0, 72, 56, 0, 0, 0,
            0, 0, 0, 64, 64, 0, 0, 0, 0, 0, 0, 56, 72, 0, 0, 0,
            0, 0, 0, 48, 80, 0, 0, 0, 0, 0, 0, 40, 88, 0, 0, 0,
            0, 0, 0, 32, 96, 0, 0, 0, 0, 0, 0, 24, 104, 0, 0, 0,
            0, 0, 0, 16, 112, 0, 0, 0, 0, 0, 0, 8, 120, 0, 0, 0,
            // Six taps of VP8, which only has every second position
            0, 0, 0, -128, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, -6, 123, 12, -1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 2, -11, 108, 36, -8, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, -9, 93, 50, -6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 3, -16, 77, 77, -16, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, -6, 50, 93, -9, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 1, -8, 36, 108, -11, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, -1, 12, 123, -6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };

    /** The position is on a whole pixel, so there is nothing to filter. */
    static final int NONE = 0;
    /** Only the 2 coefficients in the middle aren't 0. */
    static final int TAPS_2 = 1;
    /** Only the 4 or 6 coefficients in the middle aren't 0. */
    static final int TAPS_4 = 2;
    static final int TAPS_6 = 3;
    /** Both halves of the filter are the same. That's the position in the middle of two pixels. */
    static final int SYMMETRIC_8 = 4;
    /** The first and the last coefficient are -1. That's the regular filter in most other positions. */
    static final int UNIT_8 = 5;
    /** All other filters. */
    static final int TAPS_8 = 6;
    /** Which kernel every filter needs, at {@link #index(int, int)} / 8. */
    private static final byte[] KINDS = new byte[COEFFICIENTS.length / 8];
    /** How many rows in front of the current one a vertical kernel reads, for every kind of kernel. */
    private static final byte[] LEAD = {0, 0, 1, 2, 3, 3, 3};
    /** How many more rows than results a vertical kernel reads in total, for every kind of kernel. */
    private static final byte[] EXTRA = {0, 1, 3, 5, 7, 7, 7};

    /**
     * All filters for multiplications with four pixels in the 16-bit lanes of a long. There are two longs per filter, at {@link #index(int, int)} / 4: the coefficients 0, 2, 4 and 6, and the
     * coefficients 1, 3, 5 and 7. The first one is in the highest lane. So the highest lane of the product is the sum of the four pixels multiplied with their coefficients.
     */
    static final long[] PACKED = new long[COEFFICIENTS.length / 4];
    /** The same as {@link #PACKED}, but with the coefficients 0 to 3 and the coefficients 4 to 7. */
    static final long[] PACKED_HALVES = new long[COEFFICIENTS.length / 4];

    /** At {@link #index(int, int)} / 8, see {@link #isPackable(int)}. */
    private static final boolean[] PACKABLE = new boolean[KINDS.length];

    static {
        for (int i = 0; i < KINDS.length; i++) {
            KINDS[i] = (byte) (((i & 15) == 0) ? NONE : findKind(i * 8));
            // The positive coefficients of every group
            int[] sums = new int[4];
            for (int n = 0; n < 8; n++) {
                long coefficient = coefficient(i * 8, n);
                PACKED[(2 * i) + (n & 1)] += coefficient << (48 - (16 * (n >> 1)));
                PACKED_HALVES[(2 * i) + (n >> 2)] += coefficient << (48 - (16 * (n & 3)));
                sums[n & 1] += (int) Math.max(0L, coefficient);
                sums[2 + (n >> 2)] += (int) Math.max(0L, coefficient);
            }
            PACKABLE[i] = Arrays.stream(sums).max().getAsInt() <= 128;
        }
    }

    private SubpelFilters() {
    }

    private static int findKind(int index) {
        byte[] c = COEFFICIENTS;
        if ((c[index] == c[index + 7]) && (c[index + 1] == c[index + 6]) && (c[index + 2] == c[index + 5]) && (c[index + 3] == c[index + 4]) && (c[index] != 0)) return SYMMETRIC_8;
        if ((c[index] == -1) && (c[index + 7] == -1)) return UNIT_8;
        if ((c[index] != 0) || (c[index + 7] != 0)) return TAPS_8;
        if ((c[index + 1] != 0) || (c[index + 6] != 0)) return TAPS_6;
        return ((c[index + 2] != 0) || (c[index + 5] != 0)) ? TAPS_4 : TAPS_2;
    }

    /**
     * Index of the first coefficient of a filter.
     *
     * @param fraction Position between two pixels, in units of 1/16 pixels.
     */
    static int index(int filter, int fraction) {
        return (filter << 7) | (fraction << 3);
    }

    /**
     * A coefficient of a filter, also for whole pixels.
     */
    static int coefficient(int index, int i) {
        int coefficient = COEFFICIENTS[index + i];
        return (coefficient == -128) ? 128 : coefficient;
    }

    /**
     * Which kind of kernel a filter needs, from {@link #NONE} to {@link #TAPS_8}. It depends on how many coefficients aren't 0, and if they are symmetric or have a -1 at both ends.
     *
     * @param index The result of {@link #index(int, int)}.
     */
    static int kind(int index) {
        return KINDS[index >> 3];
    }

    /**
     * If a filter can use {@link #PACKED} and {@link #PACKED_HALVES}, see {@link SubpelRowFilter#packed}. Only the sharp filter close to whole pixels can't.
     */
    static boolean isPackable(int index) {
        return PACKABLE[index >> 3];
    }

    /**
     * How many rows above the block a vertical filter reads.
     *
     * @param kind The result of {@link #kind(int)}, not the index of the filter.
     */
    static int lead(int kind) {
        return LEAD[kind];
    }

    /**
     * How many more rows than the height of the block a vertical filter reads, above and below the block together.
     *
     * @param kind The result of {@link #kind(int)}, not the index of the filter.
     */
    static int extra(int kind) {
        return EXTRA[kind];
    }

}
