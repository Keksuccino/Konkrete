package de.keksuccino.persephone.media.subtitle.font;

import org.junit.jupiter.api.Test;
import java.util.BitSet;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.ints;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.segments;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterMapTest {

    /** The end of every real table in this format. */
    private static final int[] LAST_SEGMENT = {0xFFFF, 0xFFFF, 1, 0};

    private static CharacterMap open(int platform, int encoding, byte[] subtable) {
        return new CharacterMap(new FontTable(concat(shorts(0, 1, platform, encoding), ints(12), subtable)), 0, 1000);
    }

    private static CharacterMap open(int platform1, int encoding1, byte[] subtable1, int platform2, int encoding2, byte[] subtable2) {
        return new CharacterMap(new FontTable(concat(shorts(0, 2, platform1, encoding1), ints(20), shorts(platform2, encoding2), ints(20 + subtable1.length), subtable1, subtable2)), 0, 1000);
    }

    private static int[] find(CharacterMap characters, int... codepoints) {
        int[] glyphs = new int[codepoints.length];
        for (int i = 0; i < codepoints.length; i++) glyphs[i] = characters.find(codepoints[i]);
        return glyphs;
    }

    @Test
    void readsSegments() {
        // The second one has its glyphs in a list behind the segments. Its offset counts from its own position, which is followed by one other segment
        byte[] table = concat(segments('A', 'C', 10 - 'A', 0, 'a', 'c', 5, 4, 0xFFFF, 0xFFFF, 1, 0), shorts(20, 0, 30));
        assertArrayEquals(new int[] {0, 10, 12, 0, 25, 0, 35, 0, 0}, find(open(3, 1, table), '@', 'A', 'C', 'D', 'a', 'b', 'c', 0xFFFF, 0x10041));
    }

    @Test
    void readsSegmentsInWrongOrder() {
        byte[] table = segments('a', 'c', 40 - 'a', 0, 'A', 'C', 10 - 'A', 0, 'B', 'E', 20 - 'B', 0, 0xFFFF, 0xFFFF, 1, 0);
        assertArrayEquals(new int[] {10, 11, 22, 23, 40}, find(open(3, 1, table), 'A', 'B', 'D', 'E', 'a'));
    }

    @Test
    void readsOtherFormats() {
        byte[] single = concat(shorts(0, 262, 0), new byte[65], bytes(7), new byte[190]);
        assertArrayEquals(new int[] {7, 0, 0}, find(open(1, 0, single), 'A', 'B', 1000));
        assertArrayEquals(new int[] {0, 5, 6, 0}, find(open(3, 1, shorts(6, 14, 0, 'A', 2, 5, 6)), '@', 'A', 'B', 'C'));
        assertArrayEquals(new int[] {0, 5, 6, 0}, find(open(3, 10, concat(shorts(10, 0), ints(24, 0, 0x1F600, 2), shorts(5, 6))), 'A', 0x1F600, 0x1F601, 0x1F602));
        byte[] groups = ints(40, 0, 2, 'A', 'C', 10, 0x20000, 0x20005, 50);
        assertArrayEquals(new int[] {0, 10, 12, 0, 50, 55, 0}, find(open(3, 10, concat(shorts(12, 0), groups)), '@', 'A', 'C', 'D', 0x20000, 0x20005, 0x20006));
        assertArrayEquals(new int[] {0, 10, 10, 0, 50, 50, 0}, find(open(3, 10, concat(shorts(13, 0), groups)), '@', 'A', 'C', 'D', 0x20000, 0x20005, 0x20006));
        // The first bit field of this format tells which codes have 32 bits
        assertArrayEquals(new int[] {10, 55}, find(open(3, 10, concat(shorts(8, 0), ints(40, 0), new byte[8192], ints(2, 'A', 'C', 10, 0x20000, 0x20005, 50))), 'A', 0x20005));
    }

    @Test
    void prefersCompleteUnicodeForWindows() {
        byte[] first = segments(append(new int[] {'A', 'A', 5 - 'A', 0}));
        byte[] second = segments(append(new int[] {'A', 'A', 9 - 'A', 0}));
        assertEquals(9, find(first, 3, 1, second, 3, 10));
        assertEquals(5, find(first, 3, 1, second, 0, 4));
        assertEquals(9, find(first, 0, 3, second, 3, 1));
        // The last one counts for the Unicode platform, but the complete one still comes first
        assertEquals(9, find(first, 0, 1, second, 0, 3));
        assertEquals(5, find(first, 0, 4, second, 0, 3));
    }

    private static int[] append(int[] segments) {
        int[] all = new int[segments.length + LAST_SEGMENT.length];
        System.arraycopy(segments, 0, all, 0, segments.length);
        System.arraycopy(LAST_SEGMENT, 0, all, segments.length, LAST_SEGMENT.length);
        return all;
    }

    private static int find(byte[] first, int firstPlatform, int firstEncoding, byte[] second, int secondPlatform, int secondEncoding) {
        return open(firstPlatform, firstEncoding, first, secondPlatform, secondEncoding, second).find('A');
    }

    @Test
    void symbolFontsHaveTheirCharactersInThePrivateArea() {
        CharacterMap symbols = open(3, 0, segments(append(new int[] {0xF041, 0xF043, 10 - 0xF041, 0})));
        assertArrayEquals(new int[] {10, 12, 0, 10}, find(symbols, 'A', 'C', 'D', 0xF041));
        // Fonts that only claim to be symbol fonts
        assertArrayEquals(new int[] {10, 12, 0}, find(open(3, 0, segments(append(new int[] {'A', 'C', 10 - 'A', 0}))), 'A', 'C', 'D'));
    }

    @Test
    void oldArabicFontsHaveTheirOwnOrder() {
        // The letter alef is 0x41 in both encodings, in different areas
        FontTable table = new FontTable(concat(shorts(0, 1, 3, 0), ints(12), segments(append(new int[] {0xF141, 0xF141, 3 - 0xF141, 0, 0xF241, 0xF241, 4 - 0xF241, 0}))));
        assertArrayEquals(new int[] {3, 0}, find(new CharacterMap(table, 178, 1000), 0x627, 'A'));
        assertArrayEquals(new int[] {4, 0}, find(new CharacterMap(table, 179, 1000), 0x627, 'A'));
        assertArrayEquals(new int[] {0, 0}, find(new CharacterMap(table, 0, 1000), 0x627, 'A'));
    }

    @Test
    void readsOldEncodings() {
        // ä is 0x8A in Mac Roman, あ is 0x82A0 in Shift-JIS
        assertArrayEquals(new int[] {3, 0}, find(open(1, 0, shorts(6, 12, 0, 0x8A, 1, 3)), 'ä', 0x8A));
        assertArrayEquals(new int[] {3, 0}, find(open(3, 2, segments(append(new int[] {0x82A0, 0x82A0, 3 - 0x82A0, 0}))), 'あ', 0x82A0));
        // Format 2: the first byte 0x82 uses the second list, all single bytes the first one
        byte[] keys = new byte[512];
        keys[0x82 * 2 + 1] = 8;
        byte[] mixed = concat(shorts(2, 0, 0), keys, shorts('A', 1, 0, 10), shorts(0xA0, 1, 2, 4), shorts(7, 8));
        assertArrayEquals(new int[] {7, 10, 0, 0}, find(open(3, 2, mixed), 'A', 'あ', 'B', 'い'));
    }

    @Test
    void readsVariations() {
        byte[] normal = segments(append(new int[] {'A', 'C', 10 - 'A', 0}));
        // Selector FE00: the normal glyphs for A and B, and glyph 99 for C
        byte[] variations = concat(shorts(14), ints(0, 1), bytes(0, 0xFE, 0), ints(21, 29), ints(1), bytes(0, 0, 'A', 1), ints(1), bytes(0, 0, 'C', 0, 99));
        CharacterMap characters = open(3, 1, normal, 0, 5, variations);
        assertArrayEquals(new int[] {10, 11, 99, 0, 0}, new int[] {characters.find('A', 0xFE00), characters.find('B', 0xFE00), characters.find('C', 0xFE00), characters.find('D', 0xFE00), characters.find('A', 0xFE01)});
        assertEquals(12, characters.find('C'));
    }

    @Test
    void knowsTheAreasOfItsCharacters() {
        assertEquals(BitSet.valueOf(new long[] {0b1011}), open(3, 1, segments('A', 'C', 1, 0, 0x1FF, 0x1FF, 1, 0, 0x300, 0x301, 1, 0)).getPages());
        assertEquals(BitSet.valueOf(new long[] {0b110}), open(3, 1, shorts(6, 14, 0, 0x1FF, 2, 5, 6)).getPages());
        // Groups that are broken in all possible ways, and one that is fine
        BitSet pages = open(3, 10, concat(shorts(12, 0), ints(76, 0, 5, 'C', 'A', 1, -1, 5, 1, 0x200000, 0x200001, 1, 0x10FF00, 0x7FFFFFFF, 1, 0x20000, 0x20001, 1))).getPages();
        assertEquals("{512, 4351}", pages.toString());
        assertTrue(open(3, 0, segments(0xF041, 0xF043, 1, 0)).getPages().isEmpty());
    }

    @Test
    void glyphsThatDoNotExistCountAsMissing() {
        assertArrayEquals(new int[] {999, 0}, find(open(3, 1, segments(append(new int[] {'A', 'B', 999 - 'A', 0}))), 'A', 'B'));
    }

}
