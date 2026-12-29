package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.ints;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static de.keksuccino.persephone.media.subtitle.shape.aat.AppleTables.NOTHING;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AppleKerningTest {

    /** Formats of subtables. */
    private static final int PAIRS = 0;
    private static final int CONTEXTUAL = 1;
    private static final int CLASSES = 2;
    private static final int ANCHORS = 4;
    private static final int INDEXED_CLASSES = 6;

    private static final int MARK = 0x8000;
    private static final int[][] A_THEN_B = {{0, 0, 0, 0, 1, 0}, {0, 0, 0, 0, 1, 2}};

    /** a b moves together by 100. The other pairs only matter for the search. */
    private static final byte[] A_B = AppleTables.subtable(PAIRS, 0, concat(ints(3, 6, 0, 0), shorts(1, 2, -100, 2, 2, -60, 3, 1, -20)));

    private static TinyFont font(byte[]... subtables) {
        return new TinyFont("abc\u0301", 0).table("kerx", AppleTables.kerx(subtables));
    }

    @Test
    void readsPairs() {
        assertEquals("1+450 2+450@-50,0 3", font(A_B).getPositions("abc"));
        assertEquals("1 2 3", font(A_B).getPositions("abc", false));
    }

    @Test
    void readsClasses() {
        // The classes are the places of the values: a is in the second row, and c in the second column
        byte[] table = concat(ints(4, 28, 36, 48), AppleTables.values(4), AppleTables.values(0, 0, 2), shorts(0, 0, 0, -80));
        assertEquals("1+460 3+460@-40,0 1 2", font(AppleTables.subtable(CLASSES, 0, table)).getPositions("acab"));
        table = concat(ints(0, 1 << 16 | 1, 32, 40, 52), AppleTables.values(2), AppleTables.values(0, 0, 1), shorts(0, 0, 0, -80));
        assertEquals("1+460 3+460@-40,0 1 2", font(AppleTables.subtable(INDEXED_CLASSES, 0, table)).getPositions("acab"));
        // The same with 32 bits
        table = concat(ints(1, 1 << 16 | 1, 32, 42, 60), shorts(8, 1, 1), ints(2), shorts(8, 1, 3), ints(0, 0, 1), ints(0, 0, 0, -80));
        assertEquals("1+460 3+460@-40,0 1 2", font(AppleTables.subtable(INDEXED_CLASSES, 0, table)).getPositions("acab"));
    }

    @Test
    void readsPairsDependingOnNeighbors() {
        // The list starts with the distance of the b, which was the last one
        byte[] table = AppleTables.states(AppleTables.values(4, 5), A_THEN_B, new int[][] {{0, 0, NOTHING}, {1, MARK, NOTHING}, {0, MARK, 0}}, shorts(-60, 40, -1));
        TinyFont font = font(AppleTables.subtable(CONTEXTUAL, 0, table));
        assertEquals("2 1+540@40,0 2+440@-60,0 3", font.getPositions("babc"));
        assertEquals("2 1 2 3", font.getPositions("babc", false));
    }

    @Test
    void attachesMarks() {
        // The accent goes from its point at 100, 0 to the point of the a at 300, 600
        byte[] table = AppleTables.states(AppleTables.values(4, 1, 1, 5), A_THEN_B, new int[][] {{0, 0, NOTHING}, {1, MARK, NOTHING}, {1, MARK, 0}}, shorts(0, 0));
        table[16] = 1 << 6;
        byte[] points = concat(shorts(0, 0), ints(12, 26), AppleTables.values(0, 0, 0, 8), ints(1), shorts(300, 600), ints(1), shorts(100, 0));
        TinyFont font = font(AppleTables.subtable(ANCHORS, 0, table)).table("ankr", points);
        assertEquals("1 4@-300,600 2", font.getPositions("a\u0301b"));
        assertEquals("1 4@-300,600 2", font.getPositions("a\u0301b", false));
        // The second accent goes to the same point of the first one
        assertEquals("1 4@-300,600 4@-800,600", font.getPositions("a\u0301\u0301"));
    }

    @Test
    void readsOldStateTables() {
        // Everything behind the first glyph goes up by 50. This table is part of kern, and has 8 and 16-bit numbers
        byte[] states = new byte[] {0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 2};
        byte[] table = concat(shorts(6, 10, 16, 28), shorts(40), shorts(1, 2), new byte[] {4, 5}, states, shorts(16, 0, 22, 0, 16, MARK | 40), shorts(51));
        byte[] kern = concat(ints(0x10000, 1, 8 + table.length), shorts(0x4001, 0), table);
        TinyFont font = new TinyFont("abc", 0).table("kern", kern);
        assertEquals("1 2@0,50 3@0,50", font.getPositions("abc"));
        assertEquals("3 2 1", font.getPositions("cba"));
    }

    @Test
    void usesTablesThatBelongTogether() {
        byte[] single = lookup(1, 0, shorts(1, 8, 0x04, 20), coverage(1));
        TinyFont font = font(A_B).layout("GPOS", "latn", new String[] {"kern 0"}, single);
        assertEquals("1+450 2+450@-50,0", font.getPositions("ab"));
        byte[] unused = lookup(1, 0, shorts(1, 6, 0), coverage(3));
        font = font(A_B).layout("GPOS", "latn", new String[] {"kern 0"}, single).layout("GSUB", "latn", new String[] {"liga 0"}, unused);
        assertEquals("1+520 2", font.getPositions("ab"));
        font = font(A_B).layout("GPOS", "latn", new String[] {"kern 0"}, single).layout("GSUB", "latn", new String[] {"liga 0"}, unused).table("morx", AppleTables.morx(1, new int[0][]));
        assertEquals("1+450 2+450@-50,0", font.getPositions("ab"));
    }

    @Test
    void addsTracking() {
        // A tight track with 0 for 10 points and 40 for 14 points, and a loose one with 40 and 80. The size counts as 12, and the normal track is in the middle
        byte[] tracks = concat(ints(-0x10000), shorts(256, 44), ints(0x10000), shorts(257, 48));
        byte[] trak = concat(ints(0x10000), shorts(0, 12, 0, 0), shorts(2, 2), ints(36), tracks, ints(10 << 16, 14 << 16), shorts(0, 40, 40, 80));
        TinyFont font = new TinyFont("abc\u0301", 0).table("trak", trak);
        assertEquals("1 2", font.getPositions("ab"));
        font = new TinyFont("abc\u0301", 0).table("trak", trak).table("STAT", concat(ints(0x10001), shorts(8, 0, 0, 0, 0, 0, 0, 2)));
        assertEquals("1+540 2+540", font.getPositions("ab"));
    }

    @Test
    void survivesDamagedTables() {
        byte[] table = AppleTables.kerx(A_B, AppleTables.subtable(CLASSES, 0, concat(ints(4, 28, 36, 48), AppleTables.values(4), AppleTables.values(0, 0, 2), shorts(0, 0, 0, -80))));
        for (int position = 0; position < table.length; position++) {
            byte[] damaged = table.clone();
            damaged[position] = (byte) 0xFF;
            assertEquals(3, new TinyFont("abc\u0301", 0).table("kerx", damaged).getPositions("abc").split(" ").length);
        }
    }

}
