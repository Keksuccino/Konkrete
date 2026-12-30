package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Blends a second prediction into the pixels of a block with two bytes per pixel: overlapped motion compensation (section 7.11.3.10 of the specification) and inter-intra prediction (section 7.11.3.14). A weight
 * from 0 to 64 is always the one of the second prediction, the pixels of the block have 64 - weight.<br><br>
 *
 * With 10 bits, 64 * 1023 fits into the 16 bits of a lane. 12 bits need lanes with 32 bits, so there are only two pixels in a long then.
 */
final class ShortPixelBlender {

    private static final long HALVES = PixelLanes.HALVES;
    private static final long ROUNDING = ShortLanes.LANES << 5;
    private static final long WIDE_ROUNDING = 0x0000002000000020L;
    private static final long PIXELS_10 = 0x03FF * ShortLanes.LANES;

    private ShortPixelBlender() {
    }

    /**
     * Blends with one weight per row.
     *
     * @param width 2 or a multiple of 4.
     */
    static void blendRows(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] weights, int width, int height, int bitDepth) {
        for (int y = 0; y < height; y++) {
            int weight = weights[y];
            for (int x = 0; x < (2 * width); x += 8) {
                long a = (long) LONGS.get(target, offset + x);
                long b = (long) LONGS.get(second, (y * secondStride) + x);
                long pixels;
                if (bitDepth == 10) {
                    pixels = (((a * (64 - weight)) + (b * weight) + ROUNDING) >>> 6) & PIXELS_10;
                } else {
                    long even = ((a & HALVES) * (64 - weight)) + ((b & HALVES) * weight) + WIDE_ROUNDING;
                    long odd = (((a >>> 16) & HALVES) * (64 - weight)) + (((b >>> 16) & HALVES) * weight) + WIDE_ROUNDING;
                    pixels = ((even >>> 6) & HALVES) | ((odd << 10) & ~HALVES);
                }
                store(target, offset + x, width, pixels);
            }
            offset += stride;
        }
    }

    /**
     * Blends with one weight per pixel.
     *
     * @param maskStride Distance between two rows of weights. 0 if all rows have the same weights.
     * @param width 2 or a multiple of 4.
     */
    static void blend(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] mask, int maskStride, int width, int height, int bitDepth) {
        for (int x = 0; x < width; x += 4) {
            int position = offset + (2 * x);
            int secondPosition = 2 * x;
            int maskPosition = x;
            long weights = IntraLanes.spread((int) INTS.get(mask, maskPosition));
            for (int y = 0; y < height; y++) {
                // If all rows have the same weights, reading them only once also lets the JIT compiler prepare them only once
                if (maskStride != 0) weights = IntraLanes.spread((int) INTS.get(mask, maskPosition));
                long a = (long) LONGS.get(target, position);
                long b = (long) LONGS.get(second, secondPosition);
                store(target, position, width, (bitDepth == 10) ? blend(a, b, weights) : blendWide(a, b, weights));
                position += stride;
                secondPosition += secondStride;
                maskPosition += maskStride;
            }
        }
    }

    /**
     * (a * (64 - weight) + b * weight + 32) >> 6 with a different weight in every lane.
     */
    private static long blend(long a, long b, long weights) {
        // Two lanes times two weights are four products, see PixelLanes.multiply. Only the lowest and the highest one are useful, but all of them fit into 16 bits, even both products of a pixel together.
        long lowWeights = (weights & 0xFFFFL) | ((weights & 0xFFFF0000L) << 16);
        long highWeights = ((weights >>> 32) & 0xFFFFL) | ((weights >>> 16) & 0x0000FFFF00000000L);
        long low = ((a & 0xFFFFFFFFL) * (0x0000004000000040L - lowWeights)) + ((b & 0xFFFFFFFFL) * lowWeights);
        long high = ((a >>> 32) * (0x0000004000000040L - highWeights)) + ((b >>> 32) * highWeights);
        long sums = (low & 0xFFFFL) | ((low >>> 32) & 0xFFFF0000L) | ((high << 32) & 0x0000FFFF00000000L) | (high & 0xFFFF000000000000L);
        return ((sums + ROUNDING) >>> 6) & PIXELS_10;
    }

    /**
     * The same for pixels with 12 bits.
     */
    private static long blendWide(long a, long b, long weights) {
        // The four pixels one after the other. A product can't have two different weights without taking the lanes apart anyway.
        long pixels = 0L;
        for (int shift = 0; shift < 64; shift += 16) {
            int weight = (int) (weights >>> shift) & 127;
            int pixel = (((int) (a >>> shift) & 0xFFFF) * (64 - weight)) + (((int) (b >>> shift) & 0xFFFF) * weight) + 32;
            pixels |= (long) (pixel >> 6) << shift;
        }
        return pixels;
    }

    private static void store(byte[] target, int offset, int width, long pixels) {
        if (width >= 4) {
            LONGS.set(target, offset, pixels);
        } else {
            INTS.set(target, offset, (int) pixels);
        }
    }

}
