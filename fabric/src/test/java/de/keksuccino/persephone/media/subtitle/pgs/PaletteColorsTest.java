package de.keksuccino.persephone.media.subtitle.pgs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaletteColorsTest {

    /** Colors of BT.709 and BT.601, calculated with exact fractions: {Y, Cr, Cb, red, green, blue}. */
    private static final int[][] HD_COLORS = {{63, 240, 102, 255, 1, 0}, {173, 26, 42, 0, 255, 1}, {32, 118, 240, 1, 0, 255}, {126, 128, 128, 128, 128, 128}, {235, 128, 128, 255, 255, 255}, {16, 128, 128, 0, 0, 0}, {219, 138, 16, 254, 255, 0}};
    private static final int[][] SD_COLORS = {{81, 240, 90, 254, 0, 0}, {145, 34, 54, 0, 255, 1}, {41, 110, 240, 0, 0, 255}, {126, 128, 128, 128, 128, 128}, {235, 128, 128, 255, 255, 255}, {16, 128, 128, 0, 0, 0}, {210, 146, 16, 255, 255, 0}};

    @Test
    void largeGraphicsUseTheColorsOfHdVideo() {
        check(HD_COLORS, 1080);
        check(HD_COLORS, 720);
    }

    @Test
    void smallGraphicsUseTheColorsOfDvds() {
        check(SD_COLORS, 576);
        check(SD_COLORS, 480);
    }

    private static void check(int[][] colors, int height) {
        for (int[] color : colors) {
            int expected = 0xFF000000 | (color[5] << 16) | (color[4] << 8) | color[3];
            assertEquals(Integer.toHexString(expected), Integer.toHexString(convert(color[0], color[1], color[2], 255, height)));
        }
    }

    @Test
    void valuesOutsideOfTheRangeGetLimited() {
        assertEquals(0xFFFFFFFF, convert(255, 128, 128, 255, 1080));
        assertEquals(0xFF000000, convert(0, 128, 128, 255, 1080));
        assertEquals(0xFF0000FF, convert(63, 255, 102, 255, 1080));
    }

    @Test
    void colorsArePremultiplied() {
        assertEquals(0x80808080, convert(235, 128, 128, 128, 1080));
        assertEquals(0x40000040, convert(63, 240, 102, 64, 1080));
        assertEquals(0, convert(235, 128, 128, 0, 1080));
    }

    private static int convert(int y, int cr, int cb, int alpha, int height) {
        int[] palette = new int[256];
        palette[200] = (y << 24) | (cr << 16) | (cb << 8) | alpha;
        int[] target = new int[256];
        PaletteColors.convert(palette, height, target);
        assertEquals(0, target[199]);
        return target[200];
    }

}
