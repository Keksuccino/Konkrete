package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

/**
 * The intra prediction mode PAETH_PRED (section 7.11.2.2 of the specification). Every pixel is a copy of one of these three: the pixel on the left of the block in the same row, the one
 * above the block in the same column, or the one at the top left of the block. The one that is the closest to {@code left + above - top left} wins, which is what the pixel would be if the
 * colors change evenly.
 */
final class PaethIntraPredictor {

    private PaethIntraPredictor() {
    }

    /**
     * Predicts a block.<br><br>
     *
     * Inside of one row, the pixel that the specification picks only depends on the value A of the pixel above. With {@code low} and {@code high} for the smaller and the larger one of the
     * left and the top left pixel, and {@code distance} for their difference, the values of A from 0 to 255 are split into four ranges by three thresholds, and the result is A, {@code low},
     * {@code high} and A again:
     * <pre>
     * left >= top left:  low - 2 * distance + 1,  low - distance / 2,       high + 1
     * left &lt; top left:   low,                     high + distance / 2 + 1,  high + 2 * distance
     * </pre>
     * If two pixels are equally close, the left one comes first, then the one above. So every row needs three comparisons per pixel and no branches. The masks of the comparisons switch from
     * one result to the next one with an exclusive or.
     *
     * @param width 4 or a multiple of 8.
     * @param above The row above the block. The pixel in front of it has to be the one at the top left of the block.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     */
    static void predict(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = above[aboveOffset - 1] & 255;
        long above4 = IntraLanes.spreadSwapped(IntraLanes.getInt(above, aboveOffset));
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            int pixel = left[leftOffset] & 255;
            int low = Math.min(pixel, corner);
            int high = Math.max(pixel, corner);
            int distance = high - low;
            int first;
            int second;
            int third;
            if (pixel >= corner) {
                first = Math.max(low - (distance << 1) + 1, 0);
                second = Math.max(low - (distance >> 1), 0);
                third = high + 1;
            } else {
                first = low;
                second = Math.min(high + (distance >> 1) + 1, 256);
                third = Math.min(high + (distance << 1), 256);
            }
            // Adding these to a pixel sets bit 8 if the pixel isn't below the threshold
            long firstLanes = (256 - first) * IntraLanes.LANES;
            long secondLanes = (256 - second) * IntraLanes.LANES;
            long thirdLanes = (256 - third) * IntraLanes.LANES;
            if (width == 4) {
                long lowLanes = low * IntraLanes.LANES;
                long highLanes = high * IntraLanes.LANES;
                long firstMask = mask4(above4 + firstLanes);
                long secondMask = mask4(above4 + secondLanes);
                long thirdMask = mask4(above4 + thirdLanes);
                long result = above4 ^ ((above4 ^ lowLanes) & firstMask) ^ ((lowLanes ^ highLanes) & secondMask) ^ ((highLanes ^ above4) & thirdMask);
                IntraLanes.setInt(target, offset, IntraLanes.packSwapped(result));
            } else {
                paethRow(target, offset, width, above, aboveOffset, low * IntraLanes.PIXELS, high * IntraLanes.PIXELS, firstLanes, secondLanes, thirdLanes);
            }
        }
    }

    private static void paethRow(byte[] target, int offset, int width, byte[] above, int aboveOffset, long low, long high, long firstLanes, long secondLanes, long thirdLanes) {
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            long even = pixels & IntraLanes.EVEN;
            long odd = (pixels >>> 8) & IntraLanes.EVEN;
            long firstMask = mask8(even + firstLanes, odd + firstLanes);
            long secondMask = mask8(even + secondLanes, odd + secondLanes);
            long thirdMask = mask8(even + thirdLanes, odd + thirdLanes);
            IntraLanes.setLong(target, offset + x, pixels ^ ((pixels ^ low) & firstMask) ^ ((low ^ high) & secondMask) ^ ((high ^ pixels) & thirdMask));
        }
    }

    /**
     * 255 in every lane that has bit 8 set, 0 in all others.
     */
    private static long mask4(long lanes) {
        return ((lanes >>> 8) & IntraLanes.LANES) * 255L;
    }

    /**
     * 255 in every byte whose lane has bit 8 set, 0 in all others. The lanes of the even and the odd pixels end up in one long.
     */
    private static long mask8(long even, long odd) {
        return (((even >>> 8) & IntraLanes.LANES) | (odd & (IntraLanes.LANES << 8))) * 255L;
    }

}
