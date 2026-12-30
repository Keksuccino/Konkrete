package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * Horizontal filters for one strip of a block with 10 bits that has no vertical filter (the first filter of section 7.11.3.4 of the specification). See {@link ShortPixelLanes} for the formats.<br><br>
 *
 * They write predictions into {@code lanes}, or finished pixels into {@code target} if it isn't NULL. S is the sum of all pixels multiplied with the halved coefficients:
 * <ul>
 *     <li>The filter of the specification is Round2(2 * S, 3), which is (S + 2) >> 2.</li>
 *     <li>Finished pixels are Round2(128 * ((S + 2) >> 2), 11), which is (S + 34) >> 6.</li>
 * </ul>
 * {@link ShortPredictionWriter} explains how these sums fit into 16 bits, and the interfaces in {@link SubpelPredictor} explain the parameters.
 */
final class ShortSubpelRowFilter {

    private static final int PREDICTION_ROUNDING = 2;
    private static final int PIXEL_ROUNDING = 34;

    private ShortSubpelRowFilter() {
    }

    /**
     * The rounding and the bias of the sums, for all four lanes.
     */
    private static long rounding(byte[] target, int bias) {
        return (((target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING) + bias) * ShortLanes.LANES;
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        for (int y = 0; y < height; y++) {
            long half = ShortPredictionWriter.half(ShortSubpelSums.taps4(source, position, w2, w3, w4, w5) + rounding, ShortSubpelSums.center(source, position));
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            position += stride;
            offset += targetStride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        int unit = 2 * SubpelFilters.unitTap(filter);
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        for (int y = 0; y < height; y++) {
            long half = ShortPredictionWriter.half(ShortSubpelSums.taps5(source, position, unit, w2, w3, w4, w5) + rounding, ShortSubpelSums.center(source, position));
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            position += stride;
            offset += targetStride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5];
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        for (int y = 0; y < height; y++) {
            long half = ShortPredictionWriter.half(ShortSubpelSums.taps6(source, position, w2, w3, w4, w5) + rounding, ShortSubpelSums.center(source, position));
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            position += stride;
            offset += targetStride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER;
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        for (int y = 0; y < height; y++) {
            long half = ShortPredictionWriter.half(ShortSubpelSums.symmetric6(source, position, w1, w2, w3) + rounding, ShortSubpelSums.center(source, position));
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            position += stride;
            offset += targetStride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3] - ShortSubpelSums.CENTER, w4 = c[filter + 4] - ShortSubpelSums.CENTER, w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        long rounding = rounding(target, ShortPredictionWriter.HALF_BIAS);
        for (int y = 0; y < height; y++) {
            long first = ShortSubpelSums.firstHalfOf8(source, position, w0, w1, w2, w3) + rounding;
            long second = ShortSubpelSums.secondHalfOf8(source, position, w4, w5, w6, w7) + (ShortPredictionWriter.HALF_BIAS * ShortLanes.LANES);
            long half = ShortPredictionWriter.halfOfParts(first, second, ShortSubpelSums.center(source, position));
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            position += stride;
            offset += targetStride;
        }
    }

}
