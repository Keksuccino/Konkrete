package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * Vertical filters for one strip of the rows that {@link ShortSubpelRowSplitter} created (the second filter of section 7.11.3.4 of the specification), for 10 bits.<br><br>
 *
 * With H and L as the sums of the higher and lower parts multiplied with the halved coefficients, 256 * H + L is 4 times the sum T of the whole results of the first filter:
 * <ul>
 *     <li>Predictions are (T + 32) >> 6, which is H + ((L + 128) >> 8).</li>
 *     <li>Finished pixels are (T + 512) >> 10, which is (H + ((L + 2048) >> 8)) >> 4.</li>
 * </ul>
 * H is between -20580 and 36900, L between -7056 and 23184. So all sums fit into lanes with 16 bits, as soon as they have the right bias.<br><br>
 *
 * The filters write to the outputs of {@link ShortPredictionWriter#write}. The interfaces in {@link SubpelPredictor} explain the parameters.<br><br>
 *
 * The JIT compiler moves the bounds checks of all array accesses of a row in front of the loop. They are only cheap if every index is the row number times {@link ShortSubpelSums#ROW} plus a constant. That's
 * why every strip has its own array.
 */
final class ShortSubpelLaneFilter {

    private static final int ROW = ShortSubpelSums.ROW;
    /** Makes the sums of the lower parts positive. The bias of the higher parts takes it away again. */
    private static final int LOW_BIAS = 32;
    private static final long LOW_PREDICTION_ROUNDING = ((LOW_BIAS << 8) + 128) * ShortLanes.LANES;
    private static final long LOW_PIXEL_ROUNDING = ((LOW_BIAS << 8) + 2048) * ShortLanes.LANES;
    /** The filters multiply the bias of the rows with 64. Pixels must not have a bias in the end, see {@link ShortPixelLanes#store}. */
    private static final int PIXEL_BIAS = -(ShortSubpelRowSplitter.HIGH_BIAS * 64) - LOW_BIAS;
    private static final long HIGH_PREDICTION_BIAS = (ShortPixelLanes.PREDICTION_BIAS + PIXEL_BIAS) * ShortLanes.LANES;
    private static final long HIGH_PIXEL_BIAS = PIXEL_BIAS * ShortLanes.LANES;

    private ShortSubpelLaneFilter() {
    }

    /**
     * If the output is finished pixels right away. Both other kinds of output need the value of a prediction, because the average rounds twice.
     */
    private static boolean isPixels(byte[] target, long[] lanes) {
        return (target != null) && (lanes == null);
    }

    private static long join(long high, long low) {
        return high + ((low >>> 8) & PixelLanes.BYTES);
    }

    static void taps4(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        boolean pixels = isPixels(target, lanes);
        long rounding = pixels ? LOW_PIXEL_ROUNDING : LOW_PREDICTION_ROUNDING;
        long bias = pixels ? HIGH_PIXEL_BIAS : HIGH_PREDICTION_BIAS;
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long value = join(ShortSubpelSums.taps4(rows, row, w2, w3, w4, w5) + bias, ShortSubpelSums.taps4(rows, row + 1, w2, w3, w4, w5) + rounding);
            ShortPredictionWriter.write(value, target, offset, lanes, lane + y);
            offset += targetStride;
        }
    }

    static void taps5(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        // It's the first or the last one of 6 rows
        int unit = (SubpelFilters.unitTap(filter) < 0) ? 0 : (5 * ROW);
        boolean pixels = isPixels(target, lanes);
        long rounding = pixels ? LOW_PIXEL_ROUNDING : LOW_PREDICTION_ROUNDING;
        long bias = pixels ? HIGH_PIXEL_BIAS : HIGH_PREDICTION_BIAS;
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long value = join(ShortSubpelSums.taps5(rows, row, unit, w2, w3, w4, w5) + bias, ShortSubpelSums.taps5(rows, row + 1, unit, w2, w3, w4, w5) + rounding);
            ShortPredictionWriter.write(value, target, offset, lanes, lane + y);
            offset += targetStride;
        }
    }

    static void taps6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        boolean pixels = isPixels(target, lanes);
        long rounding = pixels ? LOW_PIXEL_ROUNDING : LOW_PREDICTION_ROUNDING;
        long bias = pixels ? HIGH_PIXEL_BIAS : HIGH_PREDICTION_BIAS;
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long value = join(ShortSubpelSums.taps6(rows, row, w2, w3, w4, w5) + bias, ShortSubpelSums.taps6(rows, row + 1, w2, w3, w4, w5) + rounding);
            ShortPredictionWriter.write(value, target, offset, lanes, lane + y);
            offset += targetStride;
        }
    }

    static void symmetric6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        boolean pixels = isPixels(target, lanes);
        long rounding = pixels ? LOW_PIXEL_ROUNDING : LOW_PREDICTION_ROUNDING;
        long bias = pixels ? HIGH_PIXEL_BIAS : HIGH_PREDICTION_BIAS;
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long value = join(ShortSubpelSums.symmetric6(rows, row, w1, w2, w3) + bias, ShortSubpelSums.symmetric6(rows, row + 1, w1, w2, w3) + rounding);
            ShortPredictionWriter.write(value, target, offset, lanes, lane + y);
            offset += targetStride;
        }
    }

    static void taps8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        boolean pixels = isPixels(target, lanes);
        long rounding = pixels ? LOW_PIXEL_ROUNDING : LOW_PREDICTION_ROUNDING;
        long bias = pixels ? HIGH_PIXEL_BIAS : HIGH_PREDICTION_BIAS;
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long value = join(ShortSubpelSums.taps8(rows, row, w0, w1, w2, w3, w4, w5, w6, w7) + bias, ShortSubpelSums.taps8(rows, row + 1, w0, w1, w2, w3, w4, w5, w6, w7) + rounding);
            ShortPredictionWriter.write(value, target, offset, lanes, lane + y);
            offset += targetStride;
        }
    }

}
