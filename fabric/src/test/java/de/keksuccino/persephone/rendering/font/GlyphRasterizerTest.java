package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphRasterizerTest {

    private static final int BORDER = GlyphRasterizer.PADDING * 2;

    private static LoadedFace base;

    @BeforeAll
    static void loadFont() throws Exception {
        base = LoadedFace.read(TestFonts.open(TestFonts.BASE));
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
        LoadedFace emojis = LoadedFace.read(TestFonts.open(TestFonts.COLOR_EMOJI));
        int smiley = emojis.glyphOf(0x1F600);
        GlyphRasterizer.GlyphBitmap bitmap = GlyphRasterizer.rasterizeColored(emojis, smiley, 24.0F, 9.0F);
        assertNull(bitmap.coverage());
        int[] argb = bitmap.argb();
        assertNotNull(argb);
        // It's a circle in the middle of the space it has, which is wider than the text size
        assertEquals(26 + BORDER, bitmap.width(), 1);
        assertEquals(bitmap.width(), bitmap.height(), 1);
        assertEquals(24.0F * 1.245F / 2.0F, bitmap.left() + (bitmap.width() / 2.0F), 1.0F);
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
    void imagesInFontsGetScaledToTheWantedSize() throws Exception {
        LoadedFace face = LoadedFace.read(new ByteArrayInputStream(ColorFonts.cbdt(1, 17, 40)));
        GlyphRasterizer.GlyphBitmap bitmap = GlyphRasterizer.rasterizeColored(face, ColorFonts.GLYPH, 20.0F, 7.0F);
        assertEquals(20 + BORDER, bitmap.width());
        assertEquals(10 + BORDER, bitmap.height());
        assertEquals(2 - GlyphRasterizer.PADDING, bitmap.left());
        assertEquals(-7.0F, bitmap.top() + (bitmap.height() / 2.0F));
        int[] argb = bitmap.argb();
        assertNotNull(argb);
        assertEquals(0x00FF0000, argb[0]);
        assertEquals(0xFFFF0000, argb[(bitmap.width() * 5) + 10]);
        assertTrue(GlyphRasterizer.rasterizeColored(face, 3, 20.0F, 7.0F).isEmpty());
        assertTrue(GlyphRasterizer.rasterizeColored(face, ColorFonts.GLYPH, 10_000.0F, 7.0F).isEmpty(), "far too large");
    }

    @Test
    void invisiblePixelsHaveTheColorOfTheirNeighbors() {
        int[] argb = GlyphRasterizer.addBorder(new int[]{0xFFFF0000}, 1, 1, 0, 0).argb();
        assertNotNull(argb);
        for (int i = 0; i < argb.length; i++) {
            assertEquals((i == 4) ? 0xFFFF0000 : 0x00FF0000, argb[i]);
        }
        // Wide images check many pixels at once
        int width = 200;
        int[] pixels = new int[width * 3];
        for (int x : new int[]{0, 61, 62, 63, 126, 199}) pixels[width + x] = 0x80000000 | x;
        argb = GlyphRasterizer.addBorder(pixels, width, 3, 0, 0).argb();
        for (int y = 1; y < 4; y++) {
            int row = y * (width + 2);
            assertEquals(0, argb[row + 3]);
            assertEquals(61, argb[row + 61]);
            assertEquals(63, argb[row + 65]);
            assertEquals(126, argb[row + 126]);
            assertEquals(126, argb[row + 128]);
            assertEquals(199, argb[row + 201]);
        }
        assertEquals(62, argb[(width + 2) + 63], "the average of three neighbors");
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 14, 20, 31})
    void iconsHaveSharpEdgesAtEverySize(int size) throws Exception {
        LoadedFace icons = LoadedFace.read(TestFonts.open(TestFonts.MATERIAL_ICONS));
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
