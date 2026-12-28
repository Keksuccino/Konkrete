package de.keksuccino.persephone.rendering.pixel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PixelColorsTest {

    @Test
    void mixRoundsToTheNearestValue() {
        assertEquals(0xFF808080, PixelColors.mix(0xFF000000, 0xFFFFFFFF, 0.5F));
        assertEquals(0x00FF0000, PixelColors.mix(0x00FF0000, 0xFFFF0000, 0.0F));
        assertEquals(0x80FF8000, PixelColors.mix(0x00FF0000, 0xFFFFFF00, 0.5F));
        assertEquals(0xFFFFFFFF, PixelColors.mix(0xFF000000, 0xFFFFFFFF, 3.0F));
    }

    @Test
    void factorsOnlyChangeTheirChannels() {
        assertEquals(0x80112233, PixelColors.multiplyAlpha(0xFF112233, 0.5F));
        assertEquals(0xFF112233, PixelColors.multiplyAlpha(0xFF112233, 2.0F));
        assertEquals(0x80081018, PixelColors.darken(0x80102030, 0.5F));
        assertEquals(0xFF112233, PixelColors.darken(0xFF112233, 2.0F));
        assertEquals(0x40000000, PixelColors.darken(0x40FFFFFF, -1.0F));
    }

    @Test
    void blendOverSupportsTransparencyOnBothSides() {
        assertEquals(0xFF112233, PixelColors.blendOver(0x80FFFFFF, 0xFF112233));
        assertEquals(0x80FFFFFF, PixelColors.blendOver(0x80FFFFFF, 0x00112233));
        assertEquals(0x40112233, PixelColors.blendOver(0x00FFFFFF, 0x40112233));
        assertEquals(0xFF808080, PixelColors.blendOver(0xFF000000, 0x80FFFFFF));
        // 128 of 255 over 128 of 255 covers three quarters, and two thirds of the visible color come from the top
        assertEquals(0xC0AA0055, PixelColors.blendOver(0x800000FF, 0x80FF0000));
    }

    @Test
    void manyLayersOfTheSameColorDoNotChangeIt() {
        int color = 0xFF9A7B5C;
        for (int i = 0; i < 100; i++) color = PixelColors.blendOver(color, 0x339A7B5C);
        assertEquals(0xFF9A7B5C, color);
    }

}
