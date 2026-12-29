package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.awt.Rectangle;
import java.io.ByteArrayInputStream;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorGlyphReaderTest {

    private static ColorGlyphReader read(@NotNull byte[] font) {
        OpenTypeTables tables = OpenTypeTables.parse(font);
        assertNotNull(tables);
        return ColorGlyphReader.create(tables, glyph -> new Rectangle());
    }

    private static void assertImage(int textSize, ColorGlyphReader reader, int glyph, float wantedSize) throws Exception {
        assertTrue(reader.hasColorGlyph(glyph));
        ColorGlyphReader.EmbeddedBitmap bitmap = reader.findBitmap(glyph, wantedSize);
        assertNotNull(bitmap);
        assertEquals(textSize, bitmap.ppem());
        assertEquals(textSize / 10, bitmap.offsetX());
        assertArrayEquals(ColorFonts.image(textSize), bitmap.imageData());
    }

    @ParameterizedTest
    @CsvSource({"1, 17", "1, 18", "2, 19", "3, 17", "4, 18", "5, 19"})
    void readsImages(int indexFormat, int imageFormat) throws Exception {
        ColorGlyphReader reader = read(ColorFonts.cbdt(indexFormat, imageFormat, 20));
        assertNotNull(reader);
        assertImage(20, reader, ColorFonts.GLYPH, 20.0F);
        assertNull(reader.findShapes(ColorFonts.GLYPH));
        for (int glyph : new int[]{0, 2, 0xFFFF}) {
            assertFalse(reader.hasColorGlyph(glyph));
            assertNull(reader.findBitmap(glyph, 20.0F));
        }
    }

    @Test
    void picksTheSmallestImageThatIsLargeEnough() throws Exception {
        for (byte[] font : new byte[][]{ColorFonts.cbdt(1, 17, 40, 20, 60), ColorFonts.sbix(40, 20, 60)}) {
            ColorGlyphReader reader = read(font);
            assertImage(20, reader, ColorFonts.GLYPH, 7.0F);
            assertImage(20, reader, ColorFonts.GLYPH, 20.0F);
            assertImage(40, reader, ColorFonts.GLYPH, 20.5F);
            assertImage(60, reader, ColorFonts.GLYPH, 300.0F);
        }
    }

    @Test
    void readsImagesOfApple() throws Exception {
        ColorGlyphReader reader = read(ColorFonts.sbix(30));
        assertImage(30, reader, ColorFonts.GLYPH, 30.0F);
        assertImage(30, reader, 2, 30.0F);
        for (int glyph : new int[]{0, 3, 4, 0xFFFF}) assertFalse(reader.hasColorGlyph(glyph));
    }

    @Test
    void fontsWithoutOutlinesKnowWhatTheyCanDraw() throws Exception {
        for (byte[] font : new byte[][]{ColorFonts.cbdt(1, 17, 20), ColorFonts.sbix(20)}) {
            LoadedFace face = LoadedFace.read(new ByteArrayInputStream(font));
            assertEquals(ColorFonts.GLYPH, face.glyphOf('A'));
            assertTrue(face.isVisible(ColorFonts.GLYPH));
            assertFalse(face.isVisible(3));
            assertTrue(face.hasImages());
            assertEquals(0.6F, face.tableAdvance(ColorFonts.GLYPH));
        }
    }

    @Test
    void emojisConsistOfShapes() throws Exception {
        LoadedFace face = LoadedFace.read(TestFonts.open(TestFonts.COLOR_EMOJI));
        int smiley = face.glyphOf(0x1F600);
        assertTrue(face.isVisible(smiley));
        assertTrue(face.isColorGlyph(smiley));
        assertNotNull(face.colorGlyphs());
        ColorGlyphReader reader = face.colorGlyphs().reader();
        assertNotNull(reader.findShapes(smiley));
        assertNull(reader.findBitmap(smiley, 20.0F));
        assertFalse(face.hasImages());
        // Outlines are most of the file, and AWT already has them
        assertTrue(reader.tables().data().capacity() < 2_000_000);
        assertFalse(reader.tables().has("glyf"));
    }

    @Test
    void normalFontsHaveNoColoredGlyphs() throws Exception {
        LoadedFace face = LoadedFace.read(TestFonts.open(TestFonts.BASE));
        assertFalse(face.hasColorGlyphs());
        assertNull(face.colorGlyphs());
        assertTrue(face.isVisible(face.glyphOf('A')));
        assertFalse(face.isVisible(face.glyphOf(' ')));
        assertFalse(face.isVisible(0));
    }

    @Test
    void brokenFontsAreNoProblem() throws Exception {
        assertNull(OpenTypeTables.parse(new byte[4]));
        assertNull(OpenTypeTables.parse(new byte[]{0, 1, 0, 0, (byte)0xFF, (byte)0xFF, 0, 0, 0, 0, 0, 0}));
        for (byte[] font : new byte[][]{ColorFonts.cbdt(1, 17, 20), ColorFonts.sbix(20)}) {
            for (int length = 0; length < font.length; length++) {
                OpenTypeTables tables = OpenTypeTables.parse(Arrays.copyOf(font, length));
                ColorGlyphReader reader = (tables != null) ? ColorGlyphReader.create(tables, glyph -> new Rectangle()) : null;
                if ((reader != null) && reader.hasColorGlyph(ColorFonts.GLYPH)) reader.findBitmap(ColorFonts.GLYPH, 20.0F);
            }
        }
    }

}
