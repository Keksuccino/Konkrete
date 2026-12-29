package de.keksuccino.persephone.media.subtitle.shape.aat;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.ints;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static de.keksuccino.persephone.media.subtitle.shape.aat.AppleTables.ALWAYS;
import static de.keksuccino.persephone.media.subtitle.shape.aat.AppleTables.NOTHING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MetamorphosisTest {

    /** Types of subtables. */
    private static final int REARRANGEMENT = 0;
    private static final int CONTEXTUAL = 1;
    private static final int LIGATURE = 2;
    private static final int NONCONTEXTUAL = 4;
    private static final int INSERTION = 5;

    private static final int MARK = 0x8000;
    private static final int STAY = 0x4000;
    private static final int BACKWARDS = 0x40000000;
    private static final int LOGICAL = 0x10000000;

    /** The second state is behind an a. */
    private static final int[][] A_THEN_B = {{0, 0, 0, 0, 1, 0}, {0, 0, 0, 0, 1, 2}};
    /** a, b and c have the glyphs 1 to 3 and the classes 4, 5 and none. */
    private static final byte[] CLASSES = AppleTables.values(4, 5);

    /** a b becomes glyph 4. */
    private static final byte[] LIGATURES = AppleTables.states(CLASSES, A_THEN_B, new int[][] {{0, 0, 0}, {1, MARK, 0}, {0, MARK | 0x2000, 0}}, ints(0, 0xC0000000), shorts(0, 0, 0), shorts(4));

    private static TinyFont font(byte[]... subtables) {
        return font("abc", subtables);
    }

    private static TinyFont font(String characters, byte[]... subtables) {
        return new TinyFont(characters, 3).table("morx", AppleTables.morx(1, new int[0][], subtables));
    }

    /** b behind an a becomes glyph 4, and the a becomes glyph 5. */
    private static byte[] contextual() {
        byte[] lookups = concat(ints(8, 18), AppleTables.values(1, 4), AppleTables.values(5));
        return AppleTables.states(CLASSES, A_THEN_B, new int[][] {{0, 0, NOTHING, NOTHING}, {1, MARK, NOTHING, NOTHING}, {0, 0, 1, 0}}, lookups);
    }

    @Test
    void replacesGlyphs() {
        TinyFont font = font(AppleTables.subtable(ALWAYS | NONCONTEXTUAL, 1, AppleTables.values(1, 5)), AppleTables.subtable(ALWAYS | NONCONTEXTUAL, 2, AppleTables.values(6)));
        assertEquals("1 5 3", font.getGlyphs("abc"));
    }

    @Test
    void ignoresSubtablesForVerticalText() {
        assertEquals("2", font(AppleTables.subtable(0x80000000 | NONCONTEXTUAL, 1, AppleTables.values(1, 5))).getGlyphs("b"));
    }

    @Test
    void movesGlyphs() {
        // a and b change places, like a vowel that belongs in front of its letter. Everything between them stays
        int[][] states = {{0, 0, 0, 0, 1, 0}, {0, 3, 0, 0, 1, 2}};
        TinyFont font = font("abcd", AppleTables.subtable(ALWAYS | REARRANGEMENT, 1, AppleTables.states(CLASSES, states, new int[][] {{0, 0}, {1, MARK}, {0, 0x2003}, {1, 0}})));
        assertEquals("3 2 3 4 1 2", font.getGlyphs("cacdbb"));
        assertEquals("0 1 1 1 1 5", font.getClusters("cacdbb"));
    }

    @Test
    void replacesGlyphsDependingOnNeighbors() {
        TinyFont font = font(AppleTables.subtable(ALWAYS | CONTEXTUAL, 1, contextual()));
        assertEquals("2 5 4 3 1", font.getGlyphs("babca"));
    }

    @Test
    void makesLigatures() {
        TinyFont font = font(AppleTables.subtable(ALWAYS | LIGATURE, 1, LIGATURES));
        assertEquals("2 4 3 1", font.getGlyphs("babca"));
        assertEquals("0 1 3 4", font.getClusters("babca"));
        // The removed glyph doesn't become a space
        assertEquals("4 4 3", font("ab ", AppleTables.subtable(ALWAYS | LIGATURE, 1, LIGATURES)).getGlyphs("abab "));
    }

    @Test
    void insertsGlyphs() {
        // One glyph in front of the b, two behind the a. It goes on behind them
        int[][] entries = {{0, 0, NOTHING, NOTHING}, {1, MARK, NOTHING, NOTHING}, {1, 0x0800 | 1 << 5 | 2, 0, 1}};
        TinyFont font = font(AppleTables.subtable(ALWAYS | INSERTION, 1, AppleTables.states(CLASSES, A_THEN_B, entries, shorts(4, 5, 6))));
        assertEquals("1 5 6 4 2 3", font.getGlyphs("abc"));
        assertEquals("0 0 0 1 1 2", font.getClusters("abc"));
    }

    @Test
    void knowsDirections() {
        // Tables without flags start on the left, which is the end of Hebrew text
        String text = "\u05D0\u05D1";
        assertEquals("2 1", font(text, AppleTables.subtable(ALWAYS | CONTEXTUAL, 1, contextual())).getGlyphs(text));
        assertEquals("4 5", font(text, AppleTables.subtable(ALWAYS | BACKWARDS | CONTEXTUAL, 1, contextual())).getGlyphs(text));
        assertEquals("4 5", font(text, AppleTables.subtable(ALWAYS | LOGICAL | CONTEXTUAL, 1, contextual())).getGlyphs(text));
        assertEquals("2 1", font(text, AppleTables.subtable(ALWAYS | LOGICAL | BACKWARDS | CONTEXTUAL, 1, contextual())).getGlyphs(text));
        assertEquals("4 5", font(AppleTables.subtable(ALWAYS | BACKWARDS | CONTEXTUAL, 1, contextual())).getGlyphs("ba"));
    }

    @Test
    void switchesLigatures() {
        // The ligature needs the first setting, and the other c disappears with the second one
        byte[] single = AppleTables.subtable(ALWAYS | NONCONTEXTUAL, 1, AppleTables.values(1, 2, 6));
        byte[] morx = AppleTables.morx(1, new int[][] {{1, 2, 2, -1}, {1, 3, 0, ~1}}, AppleTables.subtable(ALWAYS | LIGATURE, 2, LIGATURES), single);
        byte[] feat = concat(ints(0x10000), shorts(1, 0), ints(0), shorts(1, 1), ints(24), shorts(0, 256), shorts(2, 257));
        TinyFont font = new TinyFont("abc", 3).table("morx", morx).table("feat", feat);
        assertEquals("4 6", font.getGlyphs("abc"));
        assertEquals("1 2 3", font.getGlyphs("abc", false));
    }

    @Test
    void replacesOtherSubstitutions() {
        byte[] single = lookup(1, 0, shorts(1, 6, 4), coverage(1));
        TinyFont font = new TinyFont("abc", 3).layout("GSUB", "latn", new String[] {"liga 0"}, single);
        assertEquals("5 2 3", font.getGlyphs("abc"));
        // Unknown versions don't count
        assertEquals("5 2 3", new TinyFont("abc", 3).layout("GSUB", "latn", new String[] {"liga 0"}, single).table("morx", new byte[8]).getGlyphs("abc"));
        font = font(AppleTables.subtable(ALWAYS | LIGATURE, 1, LIGATURES)).layout("GSUB", "latn", new String[] {"liga 0"}, single);
        assertEquals("4 3", font.getGlyphs("abc"));
    }

    @Test
    void endsEndlessTables() {
        // Looks at the a forever
        int[][] states = {{0, 0, 0, 0, 1}};
        assertEquals("1 2", font(AppleTables.subtable(ALWAYS | REARRANGEMENT, 1, AppleTables.states(CLASSES, states, new int[][] {{0, 0}, {0, MARK | STAY}}))).getGlyphs("ab"));
        // Every a gets 31 new ones in front of it
        byte[] glyphs = new byte[62];
        for (int i = 1; i < glyphs.length; i += 2) glyphs[i] = 1;
        byte[] table = AppleTables.states(CLASSES, states, new int[][] {{0, 0, NOTHING, NOTHING}, {0, STAY | 0x0800 | 31 << 5, 0, NOTHING}}, glyphs);
        assertTrue(font(AppleTables.subtable(ALWAYS | INSERTION, 1, table)).getGlyphs("a").length() < 100_000);
    }

    @Test
    void survivesDamagedTables() {
        byte[] table = AppleTables.morx(1, new int[][] {{1, 2, 1, -1}}, AppleTables.subtable(ALWAYS | CONTEXTUAL, 1, contextual()), AppleTables.subtable(ALWAYS | LIGATURE, 1, LIGATURES));
        for (int position = 0; position < table.length; position++) {
            for (int value : new int[] {0, 0x7F, 0xFF}) {
                byte[] damaged = table.clone();
                damaged[position] = (byte) value;
                assertTrue(new TinyFont("abc", 3).table("morx", damaged).getGlyphs("cabab").length() < 100);
            }
        }
    }

}
