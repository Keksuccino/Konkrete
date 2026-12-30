package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * Horizontal filters for blocks with 10 bits that also have a vertical filter (the first filter of section 7.11.3.4 of the specification). {@link ShortSubpelLaneFilter} does the rest.<br><br>
 *
 * The result of the first filter has 15 bits, and the sum of the second filter would need 22 bits. To stay inside of lanes with 16 bits, every result gets split into two parts that both go through the second
 * filter separately. With S as the sum of the pixels multiplied with the halved coefficients, the result is (S + 2) >> 2 (see {@link ShortSubpelRowFilter}). So S + 2 has the result times 4, plus two bits that
 * have to be dropped. Everything above its lower byte is the one part, the lower byte without these two bits is the other one.<br><br>
 *
 * A row has {@link ShortSubpelSums#ROW} longs: the higher parts plus {@link #HIGH_BIAS}, and the lower parts. If {@code second} isn't NULL, the filters also process the strip on the right and write it there. The
 * interfaces in {@link SubpelPredictor} explain all parameters.
 */
final class ShortSubpelRowSplitter {

    /** The higher parts are between -112 and 367, so this is the smallest bias that makes all of them positive. They need 9 bits with it. */
    static final int HIGH_BIAS = 112;
    private static final long HIGH_BITS = 0x01FF * ShortLanes.LANES;
    private static final long LOW_BITS = 0x00FC * ShortLanes.LANES;
    private static final long ROUNDING = (ShortPredictionWriter.BIAS + 2) * ShortLanes.LANES;
    private static final long FIRST_HALF_ROUNDING = (ShortPredictionWriter.HALF_BIAS + 2) * ShortLanes.LANES;
    private static final long SECOND_HALF_BIAS = ShortPredictionWriter.HALF_BIAS * ShortLanes.LANES;

    private ShortSubpelRowSplitter() {
    }

    /**
     * @param half (S + 2) >> 1, see {@link ShortPredictionWriter}.
     */
    private static void split(long half, long[] rows, int row) {
        half += (HIGH_BIAS << 7) * ShortLanes.LANES;
        rows[row] = (half >>> 7) & HIGH_BITS;
        rows[row + 1] = (half << 1) & LOW_BITS;
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            int row = y * ShortSubpelSums.ROW;
            split(ShortPredictionWriter.half(ShortSubpelSums.taps4(source, position, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position)), rows, row);
            if (second != null) split(ShortPredictionWriter.half(ShortSubpelSums.taps4(source, position + 8, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position + 8)), second, row);
            position += stride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        int unit = 2 * SubpelFilters.unitTap(filter);
        for (int y = 0; y < height; y++) {
            int row = y * ShortSubpelSums.ROW;
            split(ShortPredictionWriter.half(ShortSubpelSums.taps5(source, position, unit, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position)), rows, row);
            if (second != null) split(ShortPredictionWriter.half(ShortSubpelSums.taps5(source, position + 8, unit, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position + 8)), second, row);
            position += stride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            int row = y * ShortSubpelSums.ROW;
            split(ShortPredictionWriter.half(ShortSubpelSums.taps6(source, position, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position)), rows, row);
            if (second != null) split(ShortPredictionWriter.half(ShortSubpelSums.taps6(source, position + 8, w2, w3, w4, w5) + ROUNDING, ShortSubpelSums.center(source, position + 8)), second, row);
            position += stride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER;
        for (int y = 0; y < height; y++) {
            int row = y * ShortSubpelSums.ROW;
            split(ShortPredictionWriter.half(ShortSubpelSums.symmetric6(source, position, w1, w2, w3) + ROUNDING, ShortSubpelSums.center(source, position)), rows, row);
            if (second != null) split(ShortPredictionWriter.half(ShortSubpelSums.symmetric6(source, position + 8, w1, w2, w3) + ROUNDING, ShortSubpelSums.center(source, position + 8)), second, row);
            position += stride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        for (int y = 0; y < height; y++) {
            int row = y * ShortSubpelSums.ROW;
            split(ShortPredictionWriter.halfOfParts(ShortSubpelSums.firstHalfOf8(source, position, w0, w1, w2, w3) + FIRST_HALF_ROUNDING, ShortSubpelSums.secondHalfOf8(source, position, w4, w5, w6, w7) + SECOND_HALF_BIAS, ShortSubpelSums.center(source, position)), rows, row);
            if (second != null) split(ShortPredictionWriter.halfOfParts(ShortSubpelSums.firstHalfOf8(source, position + 8, w0, w1, w2, w3) + FIRST_HALF_ROUNDING, ShortSubpelSums.secondHalfOf8(source, position + 8, w4, w5, w6, w7) + SECOND_HALF_BIAS, ShortSubpelSums.center(source, position + 8)), second, row);
            position += stride;
        }
    }

}
