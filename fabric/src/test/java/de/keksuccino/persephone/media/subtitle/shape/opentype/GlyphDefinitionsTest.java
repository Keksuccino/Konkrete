package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphDefinitionsTest {

    /** Glyph 1 is a letter, 2 a ligature, and 3 a mark of the class 5. */
    private static final byte[] TABLE = shorts(1, 0, 12, 0, 0, 24, 1, 1, 3, 1, 2, 3, 1, 3, 1, 5);

    private static GlyphDefinitions read(int size, int substitutionsSize, int positionsSize) {
        return new GlyphDefinitions(new FontTable(Arrays.copyOf(TABLE, size)), new FontTable(new byte[substitutionsSize]), new FontTable(new byte[positionsSize]));
    }

    @Test
    void readsClasses() {
        GlyphDefinitions definitions = read(TABLE.length, 0, 0);
        assertTrue(definitions.hasGlyphClasses());
        // The second time, the result comes out of the cache. Glyph 257 has the same slot as 1
        for (int i = 0; i < 2; i++) {
            assertEquals(0, definitions.getProperties(0));
            assertEquals(GlyphBuffer.BASE, definitions.getProperties(1));
            assertEquals(GlyphBuffer.LIGATURE, definitions.getProperties(2));
            assertEquals(GlyphBuffer.MARK | 0x500, definitions.getProperties(3));
            assertEquals(0, definitions.getProperties(257));
        }
    }

    @Test
    void ignoresTablesOfBrokenFonts() {
        // The sizes of Times New Roman Italic
        assertFalse(read(180, 13054, 7254).hasGlyphClasses());
        assertTrue(read(180, 13054, 7256).hasGlyphClasses());
    }

}
