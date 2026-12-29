package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every type of lookup in <code>GPOS</code>. The letters a to c are the glyphs 1 to 3, the marks are 4 (acute) and 5 (diaeresis), alef is 6, beh is 7, and 8 is a ligature.
 */
class PositioningsTest {

    private static final int IGNORE_MARKS = 0x08;
    /** Value formats. */
    private static final int X_ADVANCE = 0x04;
    private static final int X_AND_ADVANCE = 0x05;

    private static TinyFont font() {
        return new TinyFont("abc\u0301\u0308\u0627\u0628", 1);
    }

    private static TinyFont font(String feature, byte[]... lookups) {
        return font().layout("GPOS", "latn", new String[] {feature + " 0"}, lookups);
    }

    @Test
    void movesSingleGlyphs() {
        assertEquals("1+440@20,0 2", font("kern", lookup(1, 0, shorts(1, 10, X_AND_ADVANCE, 20, -60), coverage(1))).getPositions("ab"));
        assertEquals("1+440 2+520", font("kern", lookup(1, 0, shorts(2, 12, X_ADVANCE, 2, -60, 20), coverage(1, 2))).getPositions("ab"));
    }

    @Test
    void movesPairs() {
        byte[] glyphs = lookup(2, IGNORE_MARKS, shorts(1, 18, X_ADVANCE, 0, 1, 12, 1, 2, -100), coverage(1));
        assertEquals("1+400 2 1 3", font("kern", glyphs).getPositions("abac"));
        // Marks in between don't matter
        assertEquals("1+400 4+0 2", font("kern", glyphs).getPositions("a\u0301b"));
        assertEquals("1 2", font("kern", glyphs).getPositions("ab", false));
        // Classes: a is 1, all others are 0 as the first glyph. c is 1 as the second one
        byte[] classes = lookup(2, 0, shorts(2, 40, X_ADVANCE, 0, 24, 32, 2, 2, 0, 0, 0, -80), shorts(1, 1, 1, 1), shorts(1, 3, 1, 1), coverage(1, 2));
        assertEquals("1+420 3 1 2 3", font("kern", classes).getPositions("acabc"));
    }

    @Test
    void connectsCursiveLetters() {
        // a ends at (450, 100), b starts at (20, 40)
        byte[] lookup = lookup(3, 0, shorts(1, 26, 2, 0, 14, 20, 0, 1, 450, 100, 1, 20, 40), coverage(1, 2));
        assertEquals("1+450 2+480@-20,60 3", font("curs", lookup).getPositions("abc"));
    }

    @Test
    void attachesMarksToLetters() {
        // The acute has its anchor at (100, 0). a has the anchor for it at (200, 500), and b at (300, 700)
        byte[] anchors = concat(shorts(1, 12, 18, 1, 26, 38), coverage(4), coverage(1, 2), shorts(1, 0, 6, 1, 100, 0), shorts(2, 6, 12, 1, 200, 500, 1, 300, 700));
        assertEquals("1 4+0@-400,500 2 4+0@-300,700 3 4+0", font("mark", lookup(4, 0, anchors)).box(4, 100, 0, 300, 100).box(3, 0, 0, 0, 0).getPositions("a\u0301b\u0301c\u0301"));
    }

    @Test
    void attachesMarksToPartsOfLigatures() {
        byte[] ligature = lookup(4, IGNORE_MARKS, shorts(1, 18, 1, 8, 1, 4, 8, 2, 2), coverage(1));
        // The first part has its anchor at (100, 500), the second one at (300, 600)
        byte[] anchors = concat(shorts(1, 12, 18, 1, 24, 36), coverage(4), coverage(8), shorts(1, 0, 6, 1, 0, 0), shorts(1, 4), shorts(2, 6, 12, 1, 100, 500, 1, 300, 600));
        TinyFont font = font("mark", lookup(5, 0, anchors)).layout("GSUB", "latn", new String[] {"liga 0"}, ligature);
        assertEquals("8 4+0@-400,500 4+0@-200,600", font.getPositions("a\u0301b\u0301"));
        assertEquals("8 4+0@-200,600", font.getPositions("ab\u0301"));
    }

    @Test
    void attachesMarksToMarks() {
        byte[] base = lookup(4, 0, concat(shorts(1, 12, 20, 1, 26, 42), coverage(4, 5), coverage(1), shorts(2, 0, 10, 0, 10, 1, 100, 0), shorts(1, 4, 1, 200, 500)));
        byte[] mark = lookup(6, 0, concat(shorts(1, 12, 18, 1, 24, 36), coverage(5), coverage(4), shorts(1, 0, 6, 1, 100, 0), shorts(1, 4, 1, 100, 250)));
        TinyFont font = font().layout("GPOS", "latn", new String[] {"mark 0", "mkmk 1"}, base, mark);
        assertEquals("1 4+0@-400,500 5+0@-400,750", font.getPositions("a\u0301\u0308"));
        assertEquals("1 5+0@-400,500 4+0@-400,500", font.getPositions("a\u0308\u0301"));
    }

    @Test
    void appliesContextsAndExtensions() {
        // b between a and c moves up by 30
        byte[] context = lookup(8, 0, shorts(3, 1, 20, 1, 26, 1, 32, 1, 0, 1), coverage(1), coverage(2), coverage(3));
        byte[] extension = concat(shorts(9, 0, 1, 8, 1, 1, 0, 8, 1, 8, 0x02, 30), coverage(2));
        assertEquals("1 2@0,30 3 2 1 2", font("kern", context, extension).getPositions("abcbab"));
    }

    @Test
    void worksFromRightToLeft() {
        // Alef behind beh is on its left side. The advance that gets smaller is the one of the first letter
        byte[] pair = lookup(2, 0, shorts(1, 18, X_ADVANCE, 0, 1, 12, 1, 6, -100), coverage(7));
        assertEquals("6 7+400", font().layout("GPOS", "arab", new String[] {"kern 0"}, pair).getPositions("\u0628\u0627"));
    }

}
