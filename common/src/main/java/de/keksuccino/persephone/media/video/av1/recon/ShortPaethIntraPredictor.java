package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The intra prediction mode PAETH_PRED (section 7.11.2.2 of the specification) for pixels with 10 and 12 bits. {@link PaethIntraPredictor} does it for pixels with one byte, and explains how it works.
 */
final class ShortPaethIntraPredictor {

    private ShortPaethIntraPredictor() {
    }

    /**
     * Predicts a block.
     *
     * @param above The row above the block. The pixel in front of it has to be the one at the top left of the block.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     */
    static void predict(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = ShortLanes.getPixel(above, aboveOffset - 2);
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            int pixel = ShortLanes.getPixel(left, leftOffset);
            int low = Math.min(pixel, corner);
            int high = Math.max(pixel, corner);
            int distance = high - low;
            int first;
            int second;
            int third;
            if (pixel >= corner) {
                first = low - (distance << 1) + 1;
                second = low - (distance >> 1);
                third = high + 1;
            } else {
                first = low;
                second = high + (distance >> 1) + 1;
                third = high + (distance << 1);
            }
            predictRow(target, offset, width, above, aboveOffset, low * ShortLanes.LANES, high * ShortLanes.LANES, reach(first), reach(second), reach(third));
        }
    }

    /**
     * Adding the result to four pixels sets the top bits of the ones that aren't below the threshold. Thresholds are between -8189 and 12285, so nothing reaches the next lane.
     */
    private static long reach(int threshold) {
        return (0x8000 - threshold) * ShortLanes.LANES;
    }

    private static void predictRow(byte[] target, int offset, int width, byte[] above, int aboveOffset, long low, long high, long first, long second, long third) {
        for (int x = 0; x < (width << 1); x += 8) {
            long pixels = ShortLanes.getRow(above, aboveOffset + x);
            long firstMask = ShortLanes.mask((pixels + first) & ShortLanes.TOP_BITS);
            long secondMask = ShortLanes.mask((pixels + second) & ShortLanes.TOP_BITS);
            long thirdMask = ShortLanes.mask((pixels + third) & ShortLanes.TOP_BITS);
            ShortLanes.setRow(target, offset + x, pixels ^ ((pixels ^ low) & firstMask) ^ ((low ^ high) & secondMask) ^ ((high ^ pixels) & thirdMask));
        }
    }

}
