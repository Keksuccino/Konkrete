package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorGlyphReaderTest {

    @Test
    void readsImagesOfEmojis() throws Exception {
        LoadedFace face = LoadedFace.read(TestFonts.read(TestFonts.COLOR_EMOJI));
        int smiley = face.glyphOf(0x1F600);
        assertTrue(face.isColorGlyph(smiley));
        assertFalse(face.hasOutlines());
        ColorGlyphReader reader = face.colorGlyphs();
        assertNotNull(reader);
        assertNull(reader.findLayers(smiley));
        ColorGlyphReader.EmbeddedBitmap bitmap = reader.findBitmap(smiley, 20.0F);
        assertNotNull(bitmap);
        assertEquals(109, bitmap.ppem());
        assertArrayEquals(new byte[]{(byte)0x89, 'P', 'N', 'G'}, Arrays.copyOf(bitmap.imageData(), 4));
        // Emojis are wider than high in this font: 2550 units with 2048 units per em
        assertEquals(2550.0F / 2048.0F, face.tableAdvance(smiley), 1.0E-4F);
    }

    @Test
    void normalFontsHaveNoColoredGlyphs() throws Exception {
        LoadedFace face = LoadedFace.read(TestFonts.read(TestFonts.BASE));
        assertFalse(face.hasColorGlyphs());
        assertTrue(face.hasOutlines());
        assertNull(face.tables());
    }

    @Test
    void brokenFilesAreNoFonts() {
        assertNull(OpenTypeTables.parse(new byte[4]));
        assertNull(OpenTypeTables.parse(new byte[]{0, 1, 0, 0, (byte)0xFF, (byte)0xFF, 0, 0, 0, 0, 0, 0}));
    }

}
