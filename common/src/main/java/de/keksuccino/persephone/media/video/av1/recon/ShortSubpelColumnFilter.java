package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Vertical filters for one strip of a block with 10 bits that has no horizontal filter (section 7.11.3.4 of the specification). See {@link ShortPixelLanes} for the formats.<br><br>
 *
 * They write predictions into {@code lanes}, or finished pixels into {@code target} if it isn't NULL. S is the sum of all pixels multiplied with the halved coefficients. Without a horizontal filter, the first
 * step of the specification only multiplies every pixel with 16. Together with the vertical filter that's (S + 2) >> 2 for predictions and (S + 32) >> 6 for finished pixels.
 * {@link ShortPredictionWriter} explains how these sums fit into 16 bits.<br><br>
 *
 * The rows that the next row needs again stay in local variables, so every row gets loaded only once. The interfaces in {@link SubpelPredictor} explain the parameters.
 */
final class ShortSubpelColumnFilter {

    private static final int PREDICTION_ROUNDING = 2;
    private static final int PIXEL_ROUNDING = 32;

    private ShortSubpelColumnFilter() {
    }

    /**
     * The rounding and the bias of the sums, for all four lanes.
     */
    private static long rounding(byte[] target, int bias) {
        return (((target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING) + bias) * ShortLanes.LANES;
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] k = SubpelFilters.COEFFICIENTS;
        int w2 = k[filter + 2], w3 = k[filter + 3] - ShortSubpelSums.CENTER, w4 = k[filter + 4] - ShortSubpelSums.CENTER, w5 = k[filter + 5];
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        position -= stride;
        long a = (long) LONGS.get(source, position);
        long b = (long) LONGS.get(source, position + stride);
        long c = (long) LONGS.get(source, position + (2 * stride));
        position += 3 * stride;
        for (int y = 0; y < height; y++) {
            long d = (long) LONGS.get(source, position);
            long half = ShortPredictionWriter.half((a * w2) + (b * w3) + (c * w4) + (d * w5) + rounding, (b + c) << 4);
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            a = b; b = c; c = d;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] k = SubpelFilters.COEFFICIENTS;
        int w2 = k[filter + 2], w3 = k[filter + 3] - ShortSubpelSums.CENTER, w4 = k[filter + 4] - ShortSubpelSums.CENTER, w5 = k[filter + 5];
        // Counted from the last of the other 4 rows
        int unit = (SubpelFilters.unitTap(filter) - 2) * stride;
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        position -= stride;
        long a = (long) LONGS.get(source, position);
        long b = (long) LONGS.get(source, position + stride);
        long c = (long) LONGS.get(source, position + (2 * stride));
        position += 3 * stride;
        for (int y = 0; y < height; y++) {
            long d = (long) LONGS.get(source, position);
            long half = ShortPredictionWriter.half((long) LONGS.get(source, position + unit) + (a * w2) + (b * w3) + (c * w4) + (d * w5) + rounding, (b + c) << 4);
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            a = b; b = c; c = d;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] k = SubpelFilters.COEFFICIENTS;
        int w2 = k[filter + 2], w3 = k[filter + 3] - ShortSubpelSums.CENTER, w4 = k[filter + 4] - ShortSubpelSums.CENTER, w5 = k[filter + 5];
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        position -= 2 * stride;
        long a = (long) LONGS.get(source, position);
        long b = (long) LONGS.get(source, position + stride);
        long c = (long) LONGS.get(source, position + (2 * stride));
        long d = (long) LONGS.get(source, position + (3 * stride));
        long e = (long) LONGS.get(source, position + (4 * stride));
        position += 5 * stride;
        for (int y = 0; y < height; y++) {
            long f = (long) LONGS.get(source, position);
            long half = ShortPredictionWriter.half(a + (b * w2) + (c * w3) + (d * w4) + (e * w5) + f + rounding, (c + d) << 4);
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            a = b; b = c; c = d; d = e; e = f;
            position += stride;
            offset += targetStride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] k = SubpelFilters.COEFFICIENTS;
        int w1 = k[filter + 1], w2 = k[filter + 2], w3 = k[filter + 3] - ShortSubpelSums.CENTER;
        long rounding = rounding(target, ShortPredictionWriter.BIAS);
        position -= 2 * stride;
        long a = (long) LONGS.get(source, position);
        long b = (long) LONGS.get(source, position + stride);
        long c = (long) LONGS.get(source, position + (2 * stride));
        long d = (long) LONGS.get(source, position + (3 * stride));
        long e = (long) LONGS.get(source, position + (4 * stride));
        position += 5 * stride;
        for (int y = 0; y < height; y++) {
            long f = (long) LONGS.get(source, position);
            long half = ShortPredictionWriter.half(((a + f) * w1) + ((b + e) * w2) + ((c + d) * w3) + rounding, (c + d) << 4);
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            a = b; b = c; c = d; d = e; e = f;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] k = SubpelFilters.COEFFICIENTS;
        int w0 = k[filter], w1 = k[filter + 1], w2 = k[filter + 2], w3 = k[filter + 3] - ShortSubpelSums.CENTER, w4 = k[filter + 4] - ShortSubpelSums.CENTER, w5 = k[filter + 5], w6 = k[filter + 6], w7 = k[filter + 7];
        long rounding = rounding(target, ShortPredictionWriter.HALF_BIAS);
        position -= 3 * stride;
        long a = (long) LONGS.get(source, position);
        long b = (long) LONGS.get(source, position + stride);
        long c = (long) LONGS.get(source, position + (2 * stride));
        long d = (long) LONGS.get(source, position + (3 * stride));
        long e = (long) LONGS.get(source, position + (4 * stride));
        long f = (long) LONGS.get(source, position + (5 * stride));
        long g = (long) LONGS.get(source, position + (6 * stride));
        position += 7 * stride;
        for (int y = 0; y < height; y++) {
            long h = (long) LONGS.get(source, position);
            long first = (a * w0) + (b * w1) + (c * w2) + (d * w3) + rounding;
            long second = (e * w4) + (f * w5) + (g * w6) + (h * w7) + (ShortPredictionWriter.HALF_BIAS * ShortLanes.LANES);
            long half = ShortPredictionWriter.halfOfParts(first, second, (d + e) << 4);
            ShortPredictionWriter.writeHalf(half, target, offset, lanes, lane + y);
            a = b; b = c; c = d; d = e; e = f; f = g; g = h;
            position += stride;
            offset += targetStride;
        }
    }

}
