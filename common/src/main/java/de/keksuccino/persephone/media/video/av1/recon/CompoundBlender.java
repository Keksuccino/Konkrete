package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Turns two predictions of a block into its pixels (the end of section 7.11.3.1 and the sections 7.11.3.12 and 7.11.3.14 of the specification). See {@link PixelLanes} for the
 * formats. The predictions of a block are the ones of all its strips from the left to the right, each with two longs per row.<br><br>
 *
 * With the bias of the predictions, the final shift always gives results with the right bias.
 */
final class CompoundBlender {

    private static final long RESULT_BITS = PixelLanes.RESULT_BITS;
    private static final long SIGNS = 0x8000800080008000L;
    private static final long ONES = 0x0001000100010001L;
    private static final long AVERAGE_ROUNDING = ONES << 4;
    // For PixelLanes.mix. The last 4 bits of the results aren't part of the pixels, so the whole shifts are 8 and 10.
    private static final long WEIGHTED_ROUNDING = (ONES << 7) + (PixelLanes.MIX_BIAS << 4);
    private static final long MASKED_ROUNDING = (ONES << 9) + (PixelLanes.MIX_BIAS << 6);

    private CompoundBlender() {
    }

    /**
     * Mixes two predictions, and both count the same (COMPOUND_AVERAGE).
     */
    static void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height) {
        for (int x = 0; x < width; x += 8) {
            int lane = (x >> 2) * height;
            averageStrip(first, lane, second, lane, target, offset + x, stride, height);
        }
    }

    /**
     * Mixes one strip of two predictions, and both count the same (COMPOUND_AVERAGE).
     *
     * @param firstLane Index of the first long of the strip in {@code first}.
     */
    static void averageStrip(long[] first, int firstLane, long[] second, int secondLane, byte[] target, int offset, int stride, int height) {
        for (int y = 0; y < height; y++) {
            long even = first[firstLane + (2 * y)] + second[secondLane + (2 * y)] + AVERAGE_ROUNDING;
            long odd = first[firstLane + (2 * y) + 1] + second[secondLane + (2 * y) + 1] + AVERAGE_ROUNDING;
            PixelLanes.store(target, offset, even, odd, 5);
            offset += stride;
        }
    }

    /**
     * Mixes one strip of a prediction with whole pixels from a reference frame, and both count the same (COMPOUND_AVERAGE).
     */
    static void averageStrip(long[] first, int lane, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int height) {
        for (int y = 0; y < height; y++) {
            long pixels = (long) LONGS.get(second, secondPosition);
            long even = first[lane + (2 * y)] + ((pixels & PixelLanes.BYTES) << 4) + PixelLanes.PREDICTION_BIAS + AVERAGE_ROUNDING;
            long odd = first[lane + (2 * y) + 1] + ((pixels >>> 4) & (PixelLanes.BYTES << 4)) + PixelLanes.PREDICTION_BIAS + AVERAGE_ROUNDING;
            PixelLanes.store(target, offset, even, odd, 5);
            secondPosition += secondStride;
            offset += stride;
        }
    }

    /**
     * Mixes whole pixels from two reference frames, and both count the same (COMPOUND_AVERAGE). Without filters it's {@code (a + b + 1) >> 1}.
     */
    static void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height) {
        for (int x = 0; x < width; x += 8) {
            int a = firstPosition + x;
            int b = secondPosition + x;
            int position = offset + x;
            for (int y = 0; y < height; y++) {
                long pixels = IntraLanes.average2((long) LONGS.get(first, a), (long) LONGS.get(second, b));
                LONGS.set(target, position, pixels);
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
    static void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = offset + x;
            for (int y = 0; y < height; y++) {
                long even = PixelLanes.mix(first[lane], second[lane], weight, WEIGHTED_ROUNDING, 4) - PixelLanes.MIX_BIAS;
                long odd = PixelLanes.mix(first[lane + 1], second[lane + 1], weight, WEIGHTED_ROUNDING, 4) - PixelLanes.MIX_BIAS;
                PixelLanes.store(target, position, even, odd, 4);
                position += stride;
                lane += 2;
            }
        }
    }

    /**
     * Mixes two predictions with another weight for every pixel. The mask comes from {@link InterMasks#wedge} for COMPOUND_WEDGE, and from {@link #createDifferenceMask} for
     * COMPOUND_DIFFWTD.
     *
     * @param mask The weights of the first prediction, one byte from 0 to 64 per pixel. The second one gets the rest up to 64.
     */
    static void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = offset + x;
            int maskPosition = x;
            for (int y = 0; y < height; y++) {
                long weights = (long) LONGS.get(mask, maskPosition);
                int weight = (int) weights & 0xFF;
                // Difference masks have the same weight for all 8 pixels in nearly all cases. That needs only half of the time.
                if (weights == (weight * 0x0101010101010101L)) {
                    long even = PixelLanes.mix(first[lane], second[lane], weight, MASKED_ROUNDING, 6) - PixelLanes.MIX_BIAS;
                    long odd = PixelLanes.mix(first[lane + 1], second[lane + 1], weight, MASKED_ROUNDING, 6) - PixelLanes.MIX_BIAS;
                    PixelLanes.store(target, position, even, odd, 4);
                } else {
                    PixelLanes.store(target, position, masked(first[lane], second[lane], weights & PixelLanes.BYTES), masked(first[lane + 1], second[lane + 1], (weights >>> 8) & PixelLanes.BYTES), 0);
                }
                position += stride;
                maskPosition += maskStride;
                lane += 2;
            }
        }
    }

    /**
     * (a * weight + b * (64 - weight) + 512) >> 10 with a different weight in every lane.
     */
    private static long masked(long a, long b, long weights) {
        // That's (b * 64 + (a - b) * weight + 512) >> 10. The difference gets a bias of 2^14 and is split into its upper bits and its lower 7 bits, so the products fit into 16 bits.
        long difference = a - b + (ONES << 14);
        long upper = PixelLanes.multiply((difference >>> 7) & PixelLanes.BYTES, weights);
        long lower = PixelLanes.multiply(difference & 0x007F007F007F007FL, weights);
        // Everything divided by 64: only the lower part has bits that get lost, and the bias of the difference is 256 * weight after that
        long sum = (upper << 1) + b - (weights << 8) + (((lower + (ONES << 9)) >>> 6) & PixelLanes.BYTES);
        return (sum >>> 4) & RESULT_BITS;
    }

    /**
     * Creates the mask for COMPOUND_DIFFWTD (the difference weight mask process, section 7.11.3.12 of the specification). The first prediction gets a weight of 38 where both
     * are similar. The more they differ, the higher it is, up to 64.
     *
     * @param inverse If the second prediction gets these weights instead of the first one (mask_type).
     * @param mask Gets one byte per pixel, for {@link #masked(long[], long[], byte[], int, byte[], int, int, int, int)}.
     * @param width A multiple of 8.
     */
    static void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = x;
            for (int y = 0; y < height; y++) {
                // Differences from -247 to 247 give the lowest weight, and that's nearly always the case for all 8 pixels. Every lane has to be between 0 and 494 then.
                long even = first[lane] - second[lane] + (ONES * 247);
                long odd = first[lane + 1] - second[lane + 1] + (ONES * 247);
                if (((even | (even + (ONES * 17)) | odd | (odd + (ONES * 17))) & (ONES * 0xFE00)) == 0L) {
                    LONGS.set(mask, position, inverse ? (26 * 0x0101010101010101L) : (38 * 0x0101010101010101L));
                } else {
                    long weights = differenceWeights(first[lane], second[lane]) | (differenceWeights(first[lane + 1], second[lane + 1]) << 8);
                    LONGS.set(mask, position, inverse ? (0x4040404040404040L - weights) : weights);
                }
                position += maskStride;
                lane += 2;
            }
        }
    }

    /**
     * Min(64, 38 + Round2(Abs(a - b), 4) / 16).
     */
    private static long differenceWeights(long a, long b) {
        long difference = (a | SIGNS) - b;
        // Lanes without the highest bit are negative, invert them and add 1
        long negative = (~difference & SIGNS) >>> 15;
        long absolute = ((difference & ~SIGNS) ^ ((negative << 15) - negative)) + negative;
        long weights = (((absolute + (ONES << 3)) >>> 8) & PixelLanes.BYTES) + (ONES * 38L);
        // The largest possible weight is 94, so everything above 64 has the same bit as 64
        long large = (weights >>> 6) & ONES;
        return weights & ~((large << 6) - large);
    }

}
