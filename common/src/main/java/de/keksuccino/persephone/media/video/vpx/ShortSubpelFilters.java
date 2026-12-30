package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The filters of {@link SubpelFilters} for pixels with 10 bits, prepared for calculations with 16 bits.<br><br>
 *
 * S is the sum of 8 pixels multiplied with their coefficients, and the filtered pixel is {@code (S + 64) >> 7}, clipped to 0 to 1023. S needs 18 bits, but the filters calculate {@code T = (S + 64) >> 2}
 * without ever having S. It's between -13795 and 46562, so it fits into 16 bits as soon as it's clear if it's negative. The pixel is {@code T >> 5}, so all pixels that don't need clipping have a T from 0 to
 * 32767.<br><br>
 *
 * Some coefficients get split into {@code c = 4 * k + r} for that. The multiples of 4 don't need the division, and only the sum Q of the rest gets divided:
 * <pre>{@code
 * T = k2 * p2 + k3 * p3 + k4 * p4 + k5 * p5 + ((Q + 64) >> 2)
 * Q = c0 * p0 + c1 * p1 + r2 * p2 + r3 * p3 + r4 * p4 + r5 * p5 + c6 * p6 + c7 * p7
 * }</pre>
 * Q has to fit into 16 bits, together with a bias that makes it positive. For most filters, it's enough to split the two large coefficients in the middle, so k2 and k5 are 0. Only the sharp filter between two pixels
 * needs all four, see {@link #isWide}.
 */
final class ShortSubpelFilters {

    /** The number of values per filter in {@link #COEFFICIENTS}. */
    private static final int SIZE = 16;
    private static final int FILTERS = SubpelFilters.COEFFICIENTS.length / 8;
    private static final int MAXIMUM = 1023;

    /** c0, c1, r2, r3, r4, r5, c6, c7, k2, k3, k4 and k5 for every filter, at {@link #index}. */
    static final byte[] COEFFICIENTS = new byte[FILTERS * SIZE];
    /** Where k2 is. */
    static final int MULTIPLES = 8;
    /** What gets added to Q, for every filter: the bias and the 64 for rounding. */
    private static final int[] ROUNDING = new int[FILTERS];

    static {
        for (int i = 0; i < FILTERS; i++) {
            if ((split(i, 3, 4) + 64) > 0xFFFF) split(i, 2, 5);
        }
    }

    private ShortSubpelFilters() {
    }

    /**
     * Splits the coefficients from {@code first} to {@code last}.
     *
     * @return The highest Q with its bias.
     */
    private static int split(int filter, int first, int last) {
        int positive = 0;
        int negative = 0;
        for (int i = 0; i < 8; i++) {
            int rest = SubpelFilters.coefficient(filter * 8, i);
            if ((i >= first) && (i <= last)) {
                COEFFICIENTS[(filter * SIZE) + MULTIPLES + i - 2] = (byte) (rest >> 2);
                rest &= 3;
            }
            COEFFICIENTS[(filter * SIZE) + i] = (byte) rest;
            positive += Math.max(0, rest);
            negative += Math.max(0, -rest);
        }
        // A multiple of 4, so it's exact after the division too
        int bias = ((negative * MAXIMUM) + 3) & ~3;
        ROUNDING[filter] = bias + 64;
        return (positive * MAXIMUM) + bias;
    }

    /**
     * Index of the first coefficient of a filter in {@link #COEFFICIENTS}.
     *
     * @param index The result of {@link SubpelFilters#index}.
     */
    static int index(int index) {
        return index * (SIZE / 8);
    }

    /**
     * What gets added to Q, in every lane.
     *
     * @param index The result of {@link SubpelFilters#index}.
     */
    static long rounding(int index) {
        return ROUNDING[index >> 3] * ShortLanes.LANES;
    }

    /**
     * What gets added to T afterwards, to remove the bias of Q again.
     */
    static long correction(int index) {
        return -((ROUNDING[index >> 3] - 64) >> 2) * ShortLanes.LANES;
    }

    /** If k2 and k5 aren't 0. */
    static boolean isWide(int index) {
        return COEFFICIENTS[index(index) + MULTIPLES] != 0;
    }

}
