package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Turns two predictions of a block with 10 or 12 bits into its pixels (the end of section 7.11.3.1 and the sections 7.11.3.12 and 7.11.3.14 of the specification). See {@link ShortPixelLanes} for the formats.
 * The methods go through a block in strips, no matter in which order its predictions are.<br><br>
 *
 * Predictions have the same range for both bit depths. So only the last step depends on the bit depth: how many bits of the result belong to the pixel.
 */
final class ShortCompoundBlender {

    private static final long HALVES = PixelLanes.HALVES;
    private static final long BYTES = PixelLanes.BYTES;
    /** The bias of the result of {@link PixelLanes#mix} for predictions. */
    private static final long BIASES = ShortPixelLanes.PREDICTION_BIASES + PixelLanes.MIX_BIAS;

    private final int bitDepth;
    /** See {@link ShortPixelLanes#predictionShift}. */
    private final int shift;
    /** Turns the floor average of two predictions into the sum that gets shifted by {@link #shift}: (a + b + 2^shift) >> (shift + 1) is the same as (((a + b) >> 1) + 2^(shift - 1)) >> shift. */
    private final long averageBiases;

    ShortCompoundBlender(int bitDepth) {
        this.bitDepth = bitDepth;
        this.shift = ShortPixelLanes.predictionShift(bitDepth);
        this.averageBiases = (ShortPixelLanes.PREDICTION_BIAS - (1 << (this.shift - 1))) * ShortLanes.LANES;
    }

    /**
     * Mixes two predictions, and both count the same (COMPOUND_AVERAGE).
     */
    void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height) {
        int bitDepth = this.bitDepth;
        int shift = this.shift;
        long biases = this.averageBiases;
        int stripStep = ShortPixelLanes.stripStep(width, height);
        int rowStep = ShortPixelLanes.rowStep(width, height);
        for (int x = 0; x < width; x += 4) {
            int position = offset + (2 * x);
            int lane = (x >> 2) * stripStep;
            for (int y = 0; y < height; y++) {
                ShortPixelLanes.store(target, position, ShortPixelLanes.average(first[lane], second[lane]) - biases, bitDepth, shift);
                position += stride;
                lane += rowStep;
            }
        }
    }

    /**
     * Mixes one strip of a small block, and both predictions count the same (COMPOUND_AVERAGE).
     *
     * @param firstLane Index of the first long of the strip in {@code first}.
     */
    void averageStrip(long[] first, int firstLane, long[] second, int secondLane, byte[] target, int offset, int stride, int height) {
        int bitDepth = this.bitDepth;
        int shift = this.shift;
        long biases = this.averageBiases;
        for (int y = 0; y < height; y++) {
            ShortPixelLanes.store(target, offset, ShortPixelLanes.average(first[firstLane + y], second[secondLane + y]) - biases, bitDepth, shift);
            offset += stride;
        }
    }

    /**
     * Mixes one strip of a small block with whole pixels from a reference frame, and both count the same (COMPOUND_AVERAGE).
     */
    void averageStrip(long[] first, int lane, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int height) {
        int bitDepth = this.bitDepth;
        int shift = this.shift;
        long biases = this.averageBiases;
        for (int y = 0; y < height; y++) {
            long prediction = ((long) LONGS.get(second, secondPosition) << shift) + ShortPixelLanes.PREDICTION_BIASES;
            ShortPixelLanes.store(target, offset, ShortPixelLanes.average(first[lane + y], prediction) - biases, bitDepth, shift);
            secondPosition += secondStride;
            offset += stride;
        }
    }

    /**
     * Mixes whole pixels from two reference frames, and both count the same (COMPOUND_AVERAGE). Without filters it's {@code (a + b + 1) >> 1}.
     */
    static void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height) {
        for (int x = 0; x < (2 * width); x += 8) {
            int a = firstPosition + x;
            int b = secondPosition + x;
            int position = offset + x;
            for (int y = 0; y < height; y++) {
                LONGS.set(target, position, (((long) LONGS.get(first, a) + (long) LONGS.get(second, b) + ShortLanes.LANES) >>> 1) & ShortPixelLanes.LOW_15);
                a += firstStride;
                b += secondStride;
                position += stride;
            }
        }
    }

    /**
     * Mixes two predictions. The one whose reference frame is closer in time counts more (COMPOUND_DISTANCE).
     *
     * @param weight Weight of the first prediction in 1/16, from {@link InterFrameInfo#forwardWeights}. The second one gets the rest.
     */
    void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height) {
        int bitDepth = this.bitDepth;
        int shift = this.shift;
        long roundings = ((1L << (shift + 3)) * ShortLanes.LANES) + (PixelLanes.MIX_BIAS << 4);
        int stripStep = ShortPixelLanes.stripStep(width, height);
        int rowStep = ShortPixelLanes.rowStep(width, height);
        for (int x = 0; x < width; x += 4) {
            int position = offset + (2 * x);
            int lane = (x >> 2) * stripStep;
            for (int y = 0; y < height; y++) {
                ShortPixelLanes.store(target, position, PixelLanes.mix(first[lane], second[lane], weight, roundings, 4) - BIASES, bitDepth, shift);
                position += stride;
                lane += rowStep;
            }
        }
    }

    /**
     * Mixes two predictions with another weight for every pixel. The mask comes from {@link InterMasks#wedge} for COMPOUND_WEDGE, and from {@link #createDifferenceMask} for COMPOUND_DIFFWTD.
     *
     * @param mask The weights of the first prediction, one byte from 0 to 64 per pixel. The second one gets the rest up to 64.
     */
    void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height) {
        int bitDepth = this.bitDepth;
        int shift = this.shift;
        long rounding = ShortLanes.LANES << (shift + 5);
        long roundings = rounding + (PixelLanes.MIX_BIAS << 6);
        int stripStep = ShortPixelLanes.stripStep(width, height);
        int rowStep = ShortPixelLanes.rowStep(width, height);
        for (int x = 0; x < width; x += 4) {
            int position = offset + (2 * x);
            int maskPosition = x;
            int lane = (x >> 2) * stripStep;
            for (int y = 0; y < height; y++) {
                int weights = (int) INTS.get(mask, maskPosition);
                int weight = weights & 0xFF;
                long a = first[lane];
                long b = second[lane];
                // Difference masks have the same weight for all 4 pixels in more than 97% of all cases. That needs only half of the time.
                long value = (weights == (weight * 0x01010101)) ? (PixelLanes.mix(a, b, weight, roundings, 6) - BIASES) : (masked(a, b, IntraLanes.spread(weights), rounding) - ShortPixelLanes.PREDICTION_BIASES);
                ShortPixelLanes.store(target, position, value, bitDepth, shift);
                position += stride;
                maskPosition += maskStride;
                lane += rowStep;
            }
        }
    }

    /**
     * (a * weight + b * (64 - weight) + rounding) >> 6 with a different weight in every lane.
     */
    private static long masked(long a, long b, long weights, long rounding) {
        // That's b + (((a - b) * weight + rounding) >> 6). The products would need 23 bits, so the higher and the lower 8 bits of the difference get multiplied separately: b + 4 * high + ((low + rounding) >> 6).
        // Both parts of the difference have a bias of 256, which gives them 9 bits, and the products 16. The bias is 256 * weight in both products, so 1024 * weight + 4 * weight in the result.
        long high = PixelLanes.multiply(((a >>> 8) & BYTES) - ((b >>> 8) & BYTES) + (ShortLanes.LANES << 8), weights);
        long low = PixelLanes.multiply((a & BYTES) - (b & BYTES) + (ShortLanes.LANES << 8), weights);
        return b + (high << 2) + (((low + rounding) >>> 6) & (0x03FF * ShortLanes.LANES)) - (weights * 1028);
    }

    /**
     * Creates the mask for COMPOUND_DIFFWTD (the difference weight mask process, section 7.11.3.12 of the specification). The first prediction gets a weight of 38 where both are similar. The more they differ,
     * the higher it is, up to 64. It's the same for both bit depths: with 12 bits, the predictions have 2 bits less for the fraction, and the specification rounds by 2 more bits.
     *
     * @param inverse If the second prediction gets these weights instead of the first one (mask_type).
     * @param mask Gets one byte per pixel, for {@link #masked(long[], long[], byte[], int, byte[], int, int, int, int)}.
     */
    static void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height) {
        int stripStep = ShortPixelLanes.stripStep(width, height);
        int rowStep = ShortPixelLanes.rowStep(width, height);
        for (int x = 0; x < width; x += 4) {
            int position = x;
            int lane = (x >> 2) * stripStep;
            for (int y = 0; y < height; y++) {
                long a = first[lane];
                long b = second[lane];
                // Differences from -991 to 991 give the lowest weight, and that's nearly always the case for all 4 pixels. Every lane has to be between 0 and 1982 then.
                // Lanes below 0 or above 65535 can't look like that, because they are never below -56594 or above 58576.
                long small = a - b + (991 * ShortLanes.LANES);
                if (((small | (small + (65 * ShortLanes.LANES))) & (0xF800 * ShortLanes.LANES)) == 0L) {
                    INTS.set(mask, position, inverse ? (26 * 0x01010101) : (38 * 0x01010101));
                    position += maskStride;
                    lane += rowStep;
                    continue;
                }
                long weights = differenceWeights(a & HALVES, b & HALVES) | (differenceWeights((a >>> 16) & HALVES, (b >>> 16) & HALVES) << 16);
                INTS.set(mask, position, IntraLanes.pack(inverse ? ((ShortLanes.LANES << 6) - weights) : weights));
                position += maskStride;
                lane += rowStep;
            }
        }
    }

    /**
     * Min(64, 38 + Round2(Abs(a - b), 6) / 16) for two lanes with 32 bits.
     */
    private static long differenceWeights(long a, long b) {
        long difference = (a | 0x0001000000010000L) - b;
        // Lanes without bit 16 are negative, invert them and add 1
        long negative = (~difference >>> 16) & 0x0000000100000001L;
        long absolute = ((difference & HALVES) ^ ((negative << 16) - negative)) + negative;
        long weights = (((absolute + 0x0000002000000020L) >>> 10) & 0x0000007F0000007FL) + 0x0000002600000026L;
        // The largest possible weight is 94, so everything above 64 has the same bit as 64
        long large = (weights >>> 6) & 0x0000000100000001L;
        return weights & ~((large << 6) - large);
    }

}
