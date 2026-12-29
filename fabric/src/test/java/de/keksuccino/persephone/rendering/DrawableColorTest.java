package de.keksuccino.persephone.rendering;

import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.Color;

import static org.junit.jupiter.api.Assertions.*;

class DrawableColorTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "#FF8000|FFFF8000", "ff8000|FFFF8000", "#ff800040|40FF8000", "FF800000|00FF8000", "' # Ff 80 00 '|FFFF8000",
            "#f80|FFFF8800", "f804|44FF8800", "red|FFFF0000", "' Grey '|FF808080", "GREEN|FF008000", "lime|FF00FF00", "transparent|00000000", "HotPink|FFFF69B4", "lightgray|FFD3D3D3"
    })
    void parsesHexCodesAndNames(String text, String argb) {
        assertEquals(Integer.parseUnsignedInt(argb, 16), DrawableColor.parse(text).argb());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "#", "#ff", "#ff800", "#ff80000", "#ff8000400", "#gg0000", "-ff800", "reddish", "0xff8000", "##ff8000", "f#f8000", "ff8000#", "#red", "\uFF26\uFF26\uFF18\uFF10\uFF10\uFF10"})
    void rejectsEverythingElse(String text) {
        assertNull(DrawableColor.parse(text));
        assertSame(DrawableColor.BLUE, DrawableColor.parse(text, DrawableColor.BLUE));
    }

    @Test
    void hexTextsKeepEveryColor() {
        for (int argb : new int[]{0x00000000, 0xFFFFFFFF, 0x12345678, 0x80FF0001, 0x0A0B0C0D}) {
            DrawableColor color = DrawableColor.of(argb);
            assertEquals(color, DrawableColor.parse(color.toHex()));
        }
        // The alpha channel comes last in the text
        assertEquals("#34567812", DrawableColor.of(0x12345678).toHex());
    }

    @Test
    void minecraftReadsHexTextsWithoutAlpha() {
        for (int rgb : new int[]{0x000000, 0x0000FF, 0x0A0B0C, 0xFFFFFF}) {
            assertEquals(rgb, TextColor.parseColor(DrawableColor.of(0x80000000 | rgb).toRgbHex()).getOrThrow().getValue());
        }
    }

    @Test
    void createsColorsFromChannels() {
        assertEquals(0xFF0102FF, DrawableColor.of(1, 2, 300).argb());
        assertEquals(0x00010203, DrawableColor.of(1, 2, 3, -5).argb());
        assertEquals(0xFF010203, DrawableColor.ofRgb(0x010203).argb());
        assertEquals(0x8000FF00, DrawableColor.ofFloats(-1.0F, 2.0F, 0.0F, 0.5F).argb());
        assertEquals(0x80010203, DrawableColor.of(new Color(1, 2, 3, 128)).argb());
        assertEquals(new Color(1, 2, 3, 128), DrawableColor.of(1, 2, 3, 128).toAwtColor());
    }

    @Test
    void convertsHueSaturationAndBrightness() {
        float[] expected = new float[3];
        for (int rgb : new int[]{0x000000, 0xFFFFFF, 0x808080, 0xFF0000, 0x00FF00, 0x0000FF, 0xFF00FF, 0xC86432, 0x3264C8, 0x64C832, 0xC83264}) {
            DrawableColor color = DrawableColor.ofRgb(rgb);
            Color.RGBtoHSB(color.red(), color.green(), color.blue(), expected);
            assertEquals(expected[0], color.hue(), 1.0E-5F, color::toHex);
            assertEquals(expected[1], color.saturation(), 1.0E-5F, color::toHex);
            assertEquals(expected[2], color.brightness(), 1.0E-5F, color::toHex);
        }
        assertEquals(DrawableColor.ofHsb(0.25F, 1.0F, 1.0F), DrawableColor.ofHsb(-0.75F, 2.0F, 5.0F));
        assertEquals(0x80FF0000, DrawableColor.ofHsb(0.0F, 1.0F, 1.0F, 0.5F).argb());
    }

    @Test
    void hueSaturationAndBrightnessGiveTheSameColorAgain() {
        // The step is a prime number, so this covers all kinds of colors without checking all 16.7 million
        for (int rgb = 0; rgb <= 0xFFFFFF; rgb += 37) {
            DrawableColor color = DrawableColor.ofRgb(rgb);
            assertEquals(color, DrawableColor.ofHsb(color.hue(), color.saturation(), color.brightness()));
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {0.0F, 1.0F, -1.0F, -1.0E-9F, -1.0E-7F, Float.NaN, Float.POSITIVE_INFINITY})
    void huesAroundTheStartOfTheCircleAreRed(float hue) {
        // Subtracting the floor of tiny negative numbers gives exactly 1, not a number below it
        assertEquals(DrawableColor.RED, DrawableColor.ofHsb(hue, 1.0F, 1.0F));
    }

    @Test
    void replacingHueSaturationOrBrightnessKeepsEverythingElse() {
        DrawableColor color = DrawableColor.of(0x40C86432);
        assertSame(color, color.withHue(color.hue()).withSaturation(color.saturation()).withBrightness(color.brightness()));
        assertEquals(0x4032C864, color.withHue(color.hue() + (1.0F / 3.0F)).argb());
        assertEquals(0x40C8C8C8, color.withSaturation(0.0F).argb());
        assertEquals(0x40643219, color.withBrightness(100.0F / 255.0F).argb());
        assertEquals(0x40000000, color.withBrightness(-1.0F).argb());
    }

    @Test
    void darkColorsNeedWhiteText() {
        assertEquals(0.0F, DrawableColor.BLACK.luminance());
        assertEquals(1.0F, DrawableColor.WHITE.luminance(), 1.0E-6F);
        for (DrawableColor dark : new DrawableColor[]{DrawableColor.BLACK, DrawableColor.DARK_GRAY, DrawableColor.BLUE, DrawableColor.ofRgb(0x757575)}) assertTrue(dark.isDark(), dark::toHex);
        for (DrawableColor bright : new DrawableColor[]{DrawableColor.WHITE, DrawableColor.LIGHT_GRAY, DrawableColor.YELLOW, DrawableColor.GREEN, DrawableColor.ofRgb(0x777777)}) assertFalse(bright.isDark(), bright::toHex);
    }

    @Test
    void replacingTheAlphaChannelStaysInItsRange() {
        assertEquals(0x40336699, DrawableColor.withAlpha(0xFF336699, 0x40));
        assertEquals(0xFF336699, DrawableColor.withAlpha(0x00336699, 999));
        assertEquals(0x00336699, DrawableColor.withAlpha(0xFF336699, -1));
        assertEquals(0x80336699, DrawableColor.withOpacity(0x10336699, 0.5F));
        assertEquals(0x00336699, DrawableColor.withOpacity(0xFF336699, -0.5F));
        assertEquals(0xFF336699, DrawableColor.of(0x00336699).withOpacity(7.0F).argb());
    }

    @Test
    void multiplyingTheOpacityKeepsTheTransparencyTheColorHas() {
        assertEquals(0x40336699, DrawableColor.multiplyOpacity(0x80336699, 0.5F));
        assertEquals(0x80336699, DrawableColor.multiplyOpacity(0xFF336699, 0.5F));
        assertEquals(0x80336699, DrawableColor.multiplyOpacity(0x80336699, 3.0F));
        assertEquals(0x00336699, DrawableColor.multiplyOpacity(0xFF336699, -2.0F));
    }

    @Test
    void blendsColors() {
        assertEquals(DrawableColor.BLACK, DrawableColor.BLACK.blend(DrawableColor.WHITE, -1.0F));
        assertEquals(DrawableColor.WHITE, DrawableColor.BLACK.blend(DrawableColor.WHITE, 2.0F));
        assertSame(DrawableColor.BLACK, DrawableColor.BLACK.blend(DrawableColor.WHITE, Float.NaN));
        assertEquals(DrawableColor.of(128, 128, 128), DrawableColor.BLACK.blend(DrawableColor.WHITE, 0.5F));
    }

    @Test
    void invisibleColorsDoNotChangeTheLookOfABlend() {
        assertEquals(0x80FFFFFF, DrawableColor.WHITE.blend(DrawableColor.TRANSPARENT, 0.5F).argb());
        assertEquals(0x40FF0000, DrawableColor.TRANSPARENT.blend(DrawableColor.RED, 0.25F).argb());
        assertEquals(0x00800080, DrawableColor.blend(0x00FF0000, 0x000000FF, 0.5F));
        // One third of the visible color comes from the half transparent red
        assertEquals(0xC05500AA, DrawableColor.blend(0x80FF0000, 0xFF0000FF, 0.5F));
    }

    @Test
    void putsColorsOnTopOfEachOther() {
        assertEquals(DrawableColor.of(0x80FF0000), DrawableColor.WHITE.multiply(DrawableColor.of(0x80FF0000)));
        // 200 * 200 / 255 is 156.9
        assertEquals(DrawableColor.of(157, 0, 200), DrawableColor.of(200, 0, 255).multiply(DrawableColor.of(200, 200, 200)));
        assertEquals(DrawableColor.RED, DrawableColor.RED.overlay(DrawableColor.TRANSPARENT));
        assertEquals(DrawableColor.BLUE, DrawableColor.RED.overlay(DrawableColor.BLUE));
    }

}
