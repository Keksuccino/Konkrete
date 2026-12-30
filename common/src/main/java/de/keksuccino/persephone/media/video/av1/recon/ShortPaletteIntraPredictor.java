package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The palette prediction (section 7.11.4 of the specification) for pixels with 10 and 12 bits. {@link PaletteIntraPredictor} does it for pixels with one byte.
 * {@link de.keksuccino.persephone.media.video.av1.parse.BlockCommands} describes the format of the colors and the color map.
 */
final class ShortPaletteIntraPredictor {

    private ShortPaletteIntraPredictor() {
    }

    /**
     * Predicts a transform block of a palette block.<br>
     * It picks the colors of four pixels at once: the three bits of the color indexes become masks, and every mask (and every combination of masks) switches the color from one palette entry to another
     * one with an exclusive or.
     *
     * @param colors Index of the first of the four ints with the colors.
     * @param map Index of the int in the color map with the first pixel of the transform block.
     * @param mapStride Number of ints in every row of the color map.
     * @param secondHalf True if the transform block starts at the fifth pixel of that int. Only blocks with a width of 4 can do that.
     */
    static void predict(byte[] target, int offset, int stride, int width, int height, int[] commands, int colors, int map, int mapStride, boolean secondHalf) {
        long base = color(commands, colors, 0);
        long bit0 = base ^ color(commands, colors, 1);
        long bit1 = base ^ color(commands, colors, 2);
        long bits01 = bit0 ^ color(commands, colors, 2) ^ color(commands, colors, 3);
        long bit2 = base ^ color(commands, colors, 4);
        long bits02 = bit0 ^ color(commands, colors, 4) ^ color(commands, colors, 5);
        long bits12 = bit1 ^ color(commands, colors, 4) ^ color(commands, colors, 6);
        long bits012 = bits01 ^ color(commands, colors, 4) ^ color(commands, colors, 5) ^ color(commands, colors, 6) ^ color(commands, colors, 7);
        int first = secondHalf ? 4 : 0;
        for (int y = 0; y < height; y++, offset += stride, map += mapStride) {
            for (int x = 0; x < width; x += 4) {
                int pixel = first + x;
                long indexes = (commands[map + (pixel >> 3)] >>> ((pixel & 4) << 2)) & 0xFFFFL;
                indexes = (indexes | (indexes << 24)) & 0x000000FF000000FFL;
                indexes = (indexes | (indexes << 12)) & (15 * ShortLanes.LANES);
                long mask0 = mask(indexes);
                long mask1 = mask(indexes >>> 1);
                long mask2 = mask(indexes >>> 2);
                long mask01 = mask0 & mask1;
                long pixels = base ^ (bit0 & mask0) ^ (bit1 & mask1) ^ (bits01 & mask01) ^ ((bit2 ^ (bits02 & mask0) ^ (bits12 & mask1) ^ (bits012 & mask01)) & mask2);
                ShortLanes.setRow(target, offset + (x << 1), pixels);
            }
        }
    }

    /** A color of the palette in every lane. */
    private static long color(int[] commands, int colors, int index) {
        return ((commands[colors + (index >> 1)] >>> ((index & 1) << 4)) & 0xFFFF) * ShortLanes.LANES;
    }

    /** 0xFFFF in every lane that has its lowest bit set, 0 in all others. */
    private static long mask(long lanes) {
        long bits = lanes & ShortLanes.LANES;
        return (bits << 16) - bits;
    }

}
