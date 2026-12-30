package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The end of the filters in {@link ShortSubpelRowFilter}, {@link ShortSubpelColumnFilter} and {@link ShortSubpelLaneFilter} for 10 bits: rounds the sums of 4 pixels and writes them. See
 * {@link ShortPixelLanes} for the formats. The methods get inlined into the loops of the filters, and the JIT compiler makes a separate loop for every kind of output.<br><br>
 *
 * <b>Sums in 16 bits:</b> S is the sum of 8 pixels multiplied with the halved coefficients. It's between -28644 and 94116, so it doesn't fit into a lane. But the two coefficients in the middle are large and
 * positive in all filters. {@link ShortSubpelSums} takes 32 out of both, which leaves the smaller sum {@code B = S - 32 * (p3 + p4)}. It's between -32736 and 32736 for all filters except for the sharp ones
 * with 8 coefficients. All results need at least one bit less than S. So these methods calculate {@code (S + rounding) >> 1} first, which is {@code 16 * (p3 + p4) + ((B + rounding) >> 1)} and always fits.
 */
final class ShortPredictionWriter {

    private static final int BIT_DEPTH = 10;
    private static final int PREDICTION_SHIFT = 4;

    /**
     * Makes B positive. With the lowest B of -32736, the highest one of 32736 and roundings from 2 to 34, nothing else than the even numbers from 32734 to 32764 is possible here. A smaller one breaks for the
     * lowest sums, a larger one for the highest ones, and both would only show up with the most extreme pixels.
     */
    static final int BIAS = 32736;
    /** The same for the two halves of the sum for 8 coefficients, which are between -29667 and 33759 each. */
    static final int HALF_BIAS = 30720;
    /** Without a second filter, the lowest (S + rounding) >> 1 is -14321. This makes it positive. */
    private static final int SHIFT_BIAS = 14336;
    /** Turns the floor average of two predictions into the sum that gets shifted by 4: (a + b + 16) >> 5 is the same as (((a + b) >> 1) + 8) >> 4. */
    static final long AVERAGE_BIASES = (ShortPixelLanes.PREDICTION_BIAS - 8) * ShortLanes.LANES;

    private ShortPredictionWriter() {
    }

    /**
     * (S + rounding) >> 1, without a bias.
     *
     * @param sum B plus the rounding and {@link #BIAS}.
     * @param center 16 * (p3 + p4).
     */
    static long half(long sum, long center) {
        return ((sum >>> 1) & ShortPixelLanes.LOW_15) + center - ((BIAS >> 1) * ShortLanes.LANES);
    }

    /**
     * The same as {@link #half} for a B in two parts that would be too large together.
     *
     * @param first The part of the first 4 coefficients plus the rounding and {@link #HALF_BIAS}.
     * @param second The part of the last 4 coefficients plus {@link #HALF_BIAS}.
     */
    static long halfOfParts(long first, long second, long center) {
        return ShortPixelLanes.average(first, second) + center - (HALF_BIAS * ShortLanes.LANES);
    }

    /**
     * Writes the output of the only filter of a block, either as pixels (if {@code target} isn't NULL) or as predictions.
     *
     * @param half The result of {@link #half}. Its rounding depends on the output, see the filters.
     */
    static void writeHalf(long half, byte[] target, int offset, long[] lanes, int lane) {
        if (target == null) {
            lanes[lane] = (((half + (SHIFT_BIAS * ShortLanes.LANES)) >>> 1) & ShortPixelLanes.LOW_15) + ((ShortPixelLanes.PREDICTION_BIAS - (SHIFT_BIAS >> 1)) * ShortLanes.LANES);
        } else {
            ShortPixelLanes.store(target, offset, half, BIT_DEPTH, 5);
        }
    }

    /**
     * Writes the output of the second filter, either as pixels (only {@code target}), as predictions (only {@code lanes}), or as the pixels of the average with the predictions in {@code lanes} (both).
     *
     * @param value Predictions, or if only {@code target} is there, 16 * pixel plus the rounding without a bias.
     */
    static void write(long value, byte[] target, int offset, long[] lanes, int lane) {
        if (target == null) {
            lanes[lane] = value;
        } else if (lanes == null) {
            ShortPixelLanes.store(target, offset, value, BIT_DEPTH, PREDICTION_SHIFT);
        } else {
            ShortPixelLanes.store(target, offset, ShortPixelLanes.average(value, lanes[lane]) - AVERAGE_BIASES, BIT_DEPTH, PREDICTION_SHIFT);
        }
    }

}
