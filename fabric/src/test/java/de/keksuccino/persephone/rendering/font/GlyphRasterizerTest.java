package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphRasterizerTest {

    private static final int BORDER = GlyphRasterizer.PADDING * 2;

    private static LoadedFace base;

    @BeforeAll
    static void loadFont() throws Exception {
        base = LoadedFace.read(TestFonts.read(TestFonts.BASE));
    }

    @Test
    void glyphsHaveATransparentBorder() {
        GlyphRasterizer.GlyphBitmap bitmap = rasterize('H', 0.0F, 0.0F);
        for (int x = 0; x < bitmap.width(); x++) {
            assertEquals(0, coverage(bitmap, x, 0));
            assertEquals(0, coverage(bitmap, x, bitmap.height() - 1));
        }
        assertEquals(255, coverage(bitmap, bitmap.width() / 2, bitmap.height() / 2), "the line in the middle of the H");
        // The letter stands on the baseline
        assertTrue(bitmap.top() < -15);
        assertEquals(0, bitmap.top() + bitmap.height() - GlyphRasterizer.PADDING, 1);
    }

    @Test
    void subpixelsMoveTheGlyph() {
        assertEquals(0.5F, center(rasterize('l', 0.5F, 0.0F)) - center(rasterize('l', 0.0F, 0.0F)), 0.08F);
    }

    @Test
    void spacesAreInvisible() {
        assertTrue(rasterize(' ', 0.0F, 0.0F).isEmpty());
    }

    @Test
    void outlinesSurroundTheGlyph() {
        GlyphRasterizer.GlyphBitmap normal = rasterize('H', 0.0F, 0.0F);
        GlyphRasterizer.GlyphBitmap outline = rasterize('H', 0.0F, 3.0F);
        assertEquals(normal.width() + 6, outline.width(), 1);
        assertEquals(normal.height() + 6, outline.height(), 1);
        assertEquals(normal.left() - 3, outline.left(), 1);
        assertEquals(255, coverage(outline, outline.width() / 2, outline.height() / 2), "the inside is part of it");
    }

    @Test
    void emojisHaveColorsAndTheWantedSize() throws Exception {
        LoadedFace emojis = LoadedFace.read(TestFonts.read(TestFonts.COLOR_EMOJI));
        GlyphRasterizer.GlyphBitmap bitmap = GlyphRasterizer.rasterizeColored(emojis, emojis.glyphOf(0x1F600), 24.0F, 9.0F);
        assertNull(bitmap.coverage());
        int[] argb = bitmap.argb();
        assertNotNull(argb);
        // The images are 136x128 pixels big at a size of 109
        assertEquals(30 + BORDER, bitmap.width(), 1);
        assertEquals(28 + BORDER, bitmap.height(), 1);
        assertEquals(-9.0F, bitmap.top() + (bitmap.height() / 2.0F), 1.0F);
        int colorful = 0;
        for (int pixel : argb) {
            int red = (pixel >> 16) & 0xFF;
            int blue = pixel & 0xFF;
            if (((pixel >>> 24) > 200) && ((red - blue) > 60)) colorful++;
        }
        assertTrue(colorful > 100, "yellow pixels: " + colorful);
    }

    @Test
    void invisiblePixelsHaveTheColorOfTheirNeighbors() {
        int[] argb = GlyphRasterizer.addBorder(new int[]{0xFFFF0000}, 1, 1, 0, 0).argb();
        assertNotNull(argb);
        for (int i = 0; i < argb.length; i++) {
            assertEquals((i == 4) ? 0xFFFF0000 : 0x00FF0000, argb[i]);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 14, 20, 31})
    void iconsHaveSharpEdgesAtEverySize(int size) throws Exception {
        LoadedFace icons = LoadedFace.read(TestFonts.read(TestFonts.MATERIAL_ICONS));
        // The "stop" icon is a square
        IconGlyph icon = IconGlyph.load(icons, 0, 0xE047);
        assertNotNull(icon);
        assertEquals(icon.width(), icon.height(), 1.0E-4F);
        GlyphRasterizer.GlyphBitmap bitmap = GlyphRasterizer.rasterizeIcon(icon, size / icon.width());
        assertEquals(size + BORDER, bitmap.width());
        assertEquals(size + BORDER, bitmap.height());
        int middle = bitmap.height() / 2;
        assertEquals(0, coverage(bitmap, 0, middle));
        assertEquals(255, coverage(bitmap, 1, middle));
        assertEquals(255, coverage(bitmap, size, middle));
        assertEquals(0, coverage(bitmap, size + 1, middle));
        assertEquals(255, coverage(bitmap, middle, 1));
        assertEquals(255, coverage(bitmap, middle, size));
    }

    private static GlyphRasterizer.GlyphBitmap rasterize(char character, float subpixel, float outline) {
        return GlyphRasterizer.rasterizeText(base.rasterFont(FontVariant.PLAIN.ordinal(), 32), base.glyphOf(character), subpixel, outline);
    }

    private static int coverage(GlyphRasterizer.GlyphBitmap bitmap, int x, int y) {
        byte[] coverage = bitmap.coverage();
        assertNotNull(coverage);
        return coverage[(y * bitmap.width()) + x] & 0xFF;
    }

    private static float center(GlyphRasterizer.GlyphBitmap bitmap) {
        double weighted = 0.0D;
        double total = 0.0D;
        for (int y = 0; y < bitmap.height(); y++) {
            for (int x = 0; x < bitmap.width(); x++) {
                int value = coverage(bitmap, x, y);
                weighted += value * (x + bitmap.left() + 0.5D);
                total += value;
            }
        }
        return (float)(weighted / total);
    }

}
