package de.keksuccino.persephone.rendering;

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
            "#f80|FFFF8800", "f804|44FF8800", "red|FFFF0000", "' Grey '|FF808080", "GREEN|FF008000", "lime|FF00FF00", "transparent|00000000"
    })
    void parsesHexCodesAndNames(String text, String argb) {
        assertEquals(Integer.parseUnsignedInt(argb, 16), DrawableColor.parse(text).argb());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "#", "#ff", "#ff800", "#ff80000", "#ff8000400", "#gg0000", "-ff800", "reddish", "0xff8000"})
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
    void createsColorsFromChannels() {
        assertEquals(0xFF0102FF, DrawableColor.of(1, 2, 300).argb());
        assertEquals(0x00010203, DrawableColor.of(1, 2, 3, -5).argb());
        assertEquals(0xFF010203, DrawableColor.ofRgb(0x010203).argb());
        assertEquals(0x7F00FF00, DrawableColor.ofFloats(-1.0F, 2.0F, 0.0F, 0.5F).argb());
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
            DrawableColor back = DrawableColor.ofHsb(color.hue(), color.saturation(), color.brightness());
            assertEquals(color.red(), back.red(), 1, color::toHex);
            assertEquals(color.green(), back.green(), 1, color::toHex);
            assertEquals(color.blue(), back.blue(), 1, color::toHex);
        }
        assertEquals(DrawableColor.ofHsb(0.25F, 1.0F, 1.0F), DrawableColor.ofHsb(-0.75F, 2.0F, 5.0F));
    }

    @Test
    void replacingTheAlphaChannelStaysInItsRange() {
        assertEquals(0x40336699, DrawableColor.withAlpha(0xFF336699, 0x40));
        assertEquals(0xFF336699, DrawableColor.withAlpha(0x00336699, 999));
        assertEquals(0x00336699, DrawableColor.withAlpha(0xFF336699, -1));
        assertEquals(0x7F336699, DrawableColor.withOpacity(0x10336699, 0.5F));
        assertEquals(0x00336699, DrawableColor.withOpacity(0xFF336699, -0.5F));
        assertEquals(0xFF336699, DrawableColor.of(0x00336699).withOpacity(7.0F).argb());
    }

    @Test
    void multiplyingTheOpacityKeepsTheTransparencyTheColorHas() {
        assertEquals(0x40336699, DrawableColor.multiplyOpacity(0x80336699, 0.5F));
        assertEquals(0x80336699, DrawableColor.multiplyOpacity(0x80336699, 3.0F));
        assertEquals(0x00336699, DrawableColor.multiplyOpacity(0xFF336699, -2.0F));
    }

    @Test
    void mixesColors() {
        assertEquals(DrawableColor.BLACK, DrawableColor.BLACK.blend(DrawableColor.WHITE, -1.0F));
        assertEquals(DrawableColor.WHITE, DrawableColor.BLACK.blend(DrawableColor.WHITE, 2.0F));
        assertEquals(DrawableColor.of(127, 127, 127), DrawableColor.BLACK.blend(DrawableColor.WHITE, 0.5F));
        assertEquals(DrawableColor.of(0x80FF0000), DrawableColor.WHITE.multiply(DrawableColor.of(0x80FF0000)));
        assertEquals(DrawableColor.RED, DrawableColor.RED.overlay(DrawableColor.TRANSPARENT));
        assertEquals(DrawableColor.BLUE, DrawableColor.RED.overlay(DrawableColor.BLUE));
    }

}
