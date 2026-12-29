package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every type of lookup in <code>GSUB</code>. The letters a to f are the glyphs 1 to 6, the marks are 7 (acute) and 8 (dot below), the space is 9, and 11 to 14 have no character.
 */
class SubstitutionsTest {

    private static final int DOT_BELOW = 8;
    private static final int IGNORE_MARKS = 0x08;
    private static final int USE_MARK_SET = 0x10;

    /** a becomes 11. */
    private static final byte[] SINGLE = lookup(1, 0, shorts(1, 6, 10), coverage(1));

    private static TinyFont font() {
        return new TinyFont("abcdef\u0301\u0323 \u200C", 4);
    }

    private static TinyFont font(byte[]... lookups) {
        return font().layout("GSUB", "latn", new String[] {"liga 0"}, lookups);
    }

    @Test
    void replacesSingleGlyphs() {
        // Format 1 adds a number, format 2 has a list. Behind the end of the 16 bits, it starts at 0 again
        assertEquals("11 12 3", font(lookup(1, 0, shorts(1, 6, 10), coverage(1, 2))).getGlyphs("abc"));
        assertEquals("65535 2", font(lookup(1, 0, shorts(1, 6, -2), coverage(1))).getGlyphs("ab"));
        assertEquals("14 2 12", font(lookup(1, 0, shorts(2, 10, 2, 14, 12), coverage(1, 3))).getGlyphs("abc"));
    }

    @Test
    void splitsAndRemovesGlyphs() {
        byte[] lookup = lookup(2, 0, shorts(1, 20, 3, 12, 18, 18, 2, 11, 12, 0), coverage(1, 2, 3));
        assertEquals("11 12 4", font(lookup).getGlyphs("abcd"));
    }

    @Test
    void usesFirstAlternate() {
        assertEquals("13 2", font(lookup(3, 0, shorts(1, 14, 1, 8, 2, 13, 14), coverage(1))).getGlyphs("ab"));
    }

    @Test
    void formsFirstLigatureThatFits() {
        // a b c is 11, a b is 12
        byte[] parts = concat(shorts(1, 26, 1, 8, 2, 6, 14, 11, 3, 2, 3, 12, 2, 2), coverage(1));
        assertEquals("11 12 4 1", font(lookup(4, 0, parts)).getGlyphs("abcabda"));
        assertEquals("1 7 2 3", font(lookup(4, 0, parts)).getGlyphs("a\u0301bc"));
        // Marks between the letters come behind the ligature
        assertEquals("11 7 4", font(lookup(4, IGNORE_MARKS, parts)).getGlyphs("a\u0301bcd"));
        assertEquals("1 2 3", font(lookup(4, 0, parts)).getGlyphs("abc", false));
        // A non-joiner prevents it, and becomes an invisible space
        assertEquals("1 9 2 3", font(lookup(4, 0, parts)).getGlyphs("a\u200Cbc"));
        // Other invisible characters don't
        assertEquals("11 9", font(lookup(4, 0, parts)).getGlyphs("a\u200Bbc"));
    }

    @Test
    void ignoresOnlyMarksOutsideOfSet() {
        byte[] ligature = concat(shorts(4, USE_MARK_SET, 1, 10, 0), shorts(1, 18, 1, 8, 1, 4, 11, 2, 2), coverage(1));
        // GDEF 1.2 with classes for the letters and marks, and one mark set with the dot below
        byte[] definitions = concat(shorts(1, 2, 14, 0, 0, 0, 38), shorts(2, 2, 1, 6, 1, 7, 8, 3), shorts(0, 0, 0, 0), shorts(1, 1, 0, 8), coverage(DOT_BELOW));
        TinyFont font = font(ligature).table("GDEF", definitions);
        assertEquals("11 7", font.getGlyphs("a\u0301b"));
        assertEquals("1 8 2", font.getGlyphs("a\u0323b"));
    }

    @Test
    void appliesContextsInAllFormats() {
        // a followed by b: the second glyph gets replaced by lookup 1, b becomes 12
        byte[] replacement = lookup(1, 0, shorts(1, 6, 10), coverage(1, 2));
        byte[] glyphs = lookup(5, 0, shorts(1, 22, 1, 8, 1, 4, 2, 1, 2, 1, 1), coverage(1));
        byte[] classes = lookup(5, 0, shorts(2, 28, 34, 2, 0, 12, 1, 4, 2, 1, 2, 1, 1), new byte[2], coverage(1), shorts(1, 1, 2, 1, 2));
        byte[] coverages = lookup(5, 0, shorts(3, 2, 1, 14, 20, 1, 1), coverage(1), coverage(2));
        for (byte[] context : new byte[][] {glyphs, classes, coverages}) {
            TinyFont font = font(context, replacement);
            assertEquals("1 12 2 3 1", font.getGlyphs("abbca"));
        }
    }

    @Test
    void countsNewGlyphsInContexts() {
        // a followed by b and c: the first lookup doubles a, so b is the third glyph for the second one
        byte[] context = lookup(5, 0, shorts(3, 3, 2, 20, 26, 32, 0, 1, 2, 2), coverage(1), coverage(2), coverage(3));
        byte[] doubling = lookup(2, 0, shorts(1, 14, 1, 8, 2, 1, 1), coverage(1));
        assertEquals("1 1 12 3", font(context, doubling, lookup(1, 0, shorts(1, 6, 10), coverage(2))).getGlyphs("abc"));
    }

    @Test
    void appliesChainedContextsInAllFormats() {
        // a between c and b becomes 11
        byte[] glyphs = lookup(6, 0, shorts(1, 26, 1, 8, 1, 4, 1, 3, 1, 1, 2, 1, 0, 1), coverage(1));
        byte[] coverages = lookup(6, 0, shorts(3, 1, 20, 1, 26, 1, 32, 1, 0, 1), coverage(3), coverage(1), coverage(2));
        for (byte[] context : new byte[][] {glyphs, coverages}) {
            TinyFont font = font(context, SINGLE);
            assertEquals("3 11 2 1 2 3 1", font.getGlyphs("cababca"));
        }
    }

    @Test
    void appliesExtensionsAndReverseChains() {
        assertEquals("11 2", font(concat(shorts(7, 0, 1, 8, 1, 1, 0, 8, 1, 6, 10), coverage(1))).getGlyphs("ab"));
        // From the last glyph to the first one: a in front of a 11 or a b becomes 11
        assertEquals("11 11 11 2 1", font(lookup(8, 0, shorts(1, 14, 0, 1, 20, 1, 11), coverage(1), coverage(2, 11))).getGlyphs("aaaba"));
    }

    @Test
    void survivesLoops() {
        // Doubles every a and then calls itself for both of them
        byte[] doubling = lookup(2, 0, shorts(1, 14, 1, 8, 2, 1, 1), coverage(1));
        byte[] loop = lookup(5, 0, shorts(3, 1, 3, 18, 0, 1, 0, 0, 0, 0), coverage(1));
        String result = font(loop, doubling).getGlyphs("aa");
        assertTrue(result.length() < 200_000);
        assertTrue(result.startsWith("1 1"));
    }

    @Test
    void choosesTagOfScript() {
        String[] feature = {"liga 0"};
        assertEquals("11", font().layout("GSUB", "DFLT", feature, SINGLE).getGlyphs("a"));
        assertEquals("1", font().layout("GSUB", "grek", feature, SINGLE).getGlyphs("a"));
        // This feature is off by default
        assertEquals("1", font().layout("GSUB", "latn", new String[] {"smcp 0"}, SINGLE).getGlyphs("a"));
    }

}
