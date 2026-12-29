package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;

class KerningTableTest {

    private static final int HORIZONTAL = 0x01;
    private static final int FORMAT_2 = 0x0200;

    /** a b moves together by 100, b c moves apart by 60. */
    private static final byte[] PAIRS = shorts(0, 1, 0, 26, HORIZONTAL, 2, 12, 1, 0, 1, 2, -100, 2, 3, 60);

    private static TinyFont font(byte[] table) {
        return new TinyFont("abc\u0301", 0).table("kern", table);
    }

    @Test
    void readsPairs() {
        // Both letters get one half of the distance
        assertEquals("1+450 2+480@-50,0 3+530@30,0 1 3", font(PAIRS).getPositions("abcac"));
        assertEquals("1 2 3", font(PAIRS).getPositions("abc", false));
    }

    @Test
    void readsClasses() {
        // Rows: all other glyphs, a. Columns: all other glyphs, c. The offsets of the rows count from the start of the subtable
        byte[] table = shorts(0, 1, 0, 34, HORIZONTAL | FORMAT_2, 4, 14, 20, 26, 1, 1, 30, 3, 1, 2, 0, 0, 0, -80);
        assertEquals("1+460 3+460@-40,0 1 2 3", font(table).getPositions("acabc"));
    }

    @Test
    void doesNothingIfFontHasNewerKerning() {
        byte[] single = lookup(1, 0, shorts(1, 8, 0x04, 20), coverage(1));
        assertEquals("1+520 2", font(PAIRS).layout("GPOS", "latn", new String[] {"kern 0"}, single).getPositions("ab"));
        // A table without this feature doesn't count
        assertEquals("1+450 2+450@-50,0", font(PAIRS).layout("GPOS", "latn", new String[] {"size 0"}, single).getPositions("ab"));
    }

    @Test
    void survivesDamagedTables() {
        for (int position = 0; position < PAIRS.length; position++) {
            byte[] table = concat(PAIRS);
            table[position] = (byte) 0xFF;
            assertEquals(3, font(table).getPositions("abc").split(" ").length);
        }
    }

}
