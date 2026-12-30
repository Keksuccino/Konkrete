package de.keksuccino.persephone.media.video.av1.recon;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The sums of all kinds of filters (see {@link SubpelFilters}) for four pixels with two bytes each. Every kind only has the multiplications it needs. The coefficients have their names from their position in
 * {@link SubpelFilters#COEFFICIENTS}, and all of them belong to {@link ShortPredictionWriter}, which explains why 32 is missing in the coefficients w3 and w4 of the horizontal sums.<br><br>
 *
 * The first methods filter pixels horizontally, starting at the byte position of the first of the four pixels. The other methods filter vertically, one long of every row. {@code row} is the index of the long
 * in the first row that the filter reads. Their coefficients are complete.<br><br>
 *
 * The methods have to stay small, so they always get inlined.
 */
final class ShortSubpelSums {

    /** Distance between two rows in the arrays that the vertical sums read, see {@link ShortSubpelRowSplitter}. */
    static final int ROW = 2;
    /** What {@link ShortPredictionWriter} takes out of the coefficients w3 and w4. */
    static final int CENTER = 32;

    private ShortSubpelSums() {
    }

    private static long pixels(byte[] source, int position) {
        return (long) LONGS.get(source, position);
    }

    /**
     * The part of the sum that is missing in the other methods, divided by 2: 16 times the sum of the two pixels in the middle.
     */
    static long center(byte[] source, int position) {
        return (pixels(source, position) + pixels(source, position + 2)) << 4;
    }

    static long taps4(byte[] source, int position, int w2, int w3, int w4, int w5) {
        return (pixels(source, position - 2) * w2) + (pixels(source, position) * w3) + (pixels(source, position + 2) * w4) + (pixels(source, position + 4) * w5);
    }

    /**
     * @param unit Distance between the first pixel and the one with the coefficient 1, in bytes.
     */
    static long taps5(byte[] source, int position, int unit, int w2, int w3, int w4, int w5) {
        return pixels(source, position + unit) + taps4(source, position, w2, w3, w4, w5);
    }

    static long taps6(byte[] source, int position, int w2, int w3, int w4, int w5) {
        return pixels(source, position - 4) + taps4(source, position, w2, w3, w4, w5) + pixels(source, position + 6);
    }

    static long symmetric6(byte[] source, int position, int w1, int w2, int w3) {
        return ((pixels(source, position - 4) + pixels(source, position + 6)) * w1) + ((pixels(source, position - 2) + pixels(source, position + 4)) * w2) + ((pixels(source, position) + pixels(source, position + 2)) * w3);
    }

    /**
     * The sum of the first 4 of 8 coefficients. Both halves together would be too large for a lane.
     */
    static long firstHalfOf8(byte[] source, int position, int w0, int w1, int w2, int w3) {
        return (pixels(source, position - 6) * w0) + (pixels(source, position - 4) * w1) + (pixels(source, position - 2) * w2) + (pixels(source, position) * w3);
    }

    static long secondHalfOf8(byte[] source, int position, int w4, int w5, int w6, int w7) {
        return (pixels(source, position + 2) * w4) + (pixels(source, position + 4) * w5) + (pixels(source, position + 6) * w6) + (pixels(source, position + 8) * w7);
    }

    static long taps4(long[] rows, int row, int w2, int w3, int w4, int w5) {
        return (rows[row] * w2) + (rows[row + ROW] * w3) + (rows[row + (2 * ROW)] * w4) + (rows[row + (3 * ROW)] * w5);
    }

    static long taps5(long[] rows, int row, int unit, int w2, int w3, int w4, int w5) {
        return rows[row + unit] + (rows[row + ROW] * w2) + (rows[row + (2 * ROW)] * w3) + (rows[row + (3 * ROW)] * w4) + (rows[row + (4 * ROW)] * w5);
    }

    static long taps6(long[] rows, int row, int w2, int w3, int w4, int w5) {
        return rows[row] + (rows[row + ROW] * w2) + (rows[row + (2 * ROW)] * w3) + (rows[row + (3 * ROW)] * w4) + (rows[row + (4 * ROW)] * w5) + rows[row + (5 * ROW)];
    }

    static long symmetric6(long[] rows, int row, int w1, int w2, int w3) {
        return ((rows[row] + rows[row + (5 * ROW)]) * w1) + ((rows[row + ROW] + rows[row + (4 * ROW)]) * w2) + ((rows[row + (2 * ROW)] + rows[row + (3 * ROW)]) * w3);
    }

    static long taps8(long[] rows, int row, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7) {
        return (rows[row] * w0) + (rows[row + ROW] * w1) + (rows[row + (2 * ROW)] * w2) + (rows[row + (3 * ROW)] * w3) + (rows[row + (4 * ROW)] * w4) + (rows[row + (5 * ROW)] * w5) + (rows[row + (6 * ROW)] * w6) + (rows[row + (7 * ROW)] * w7);
    }

}
