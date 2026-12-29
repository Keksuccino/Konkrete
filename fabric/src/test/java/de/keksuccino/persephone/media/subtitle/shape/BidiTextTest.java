package de.keksuccino.persephone.media.subtitle.shape;

import org.junit.jupiter.api.Test;
import java.text.Bidi;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BidiTextTest {

    private final BidiText bidi = new BidiText();

    /**
     * @return The levels, one digit per character.
     */
    private String getLevels(String text, boolean automatic, boolean brackets) {
        int[] codepoints = text.codePoints().toArray();
        byte[] levels = new byte[codepoints.length];
        this.bidi.getLevels(codepoints, 0, codepoints.length, automatic, brackets, levels);
        StringBuilder result = new StringBuilder();
        for (byte level : levels) result.append(level);
        return result.toString();
    }

    /**
     * @return The text as it stands on the screen, from left to right.
     */
    private String getVisualText(String text, boolean automatic) {
        int[] codepoints = text.codePoints().toArray();
        byte[] levels = new byte[codepoints.length];
        int[] order = new int[codepoints.length];
        int paragraphLevel = this.bidi.getLevels(codepoints, 0, codepoints.length, automatic, true, levels);
        BidiText.reorder(codepoints, 0, codepoints.length, paragraphLevel, levels, order);
        StringBuilder result = new StringBuilder();
        for (int index : order) result.appendCodePoint(codepoints[index]);
        return result.toString();
    }

    @Test
    void findsRightToLeftText() {
        assertFalse(BidiText.hasRightToLeft("Text, 123 (日本語)".codePoints().toArray(), 0, 15));
        assertTrue(BidiText.hasRightToLeft("a\u05D0".codePoints().toArray(), 0, 2));
        assertTrue(BidiText.hasRightToLeft("a\u202Eb".codePoints().toArray(), 0, 3));
        assertFalse(BidiText.hasRightToLeft("a\u05D0b".codePoints().toArray(), 2, 3));
    }

    @Test
    void resolvesLevels() {
        assertEquals("0000", this.getLevels("ab 1", true, true));
        assertEquals("0001110", this.getLevels("ab \u05D0 \u05D1c", false, true));
        // Numbers stay in their order inside of Hebrew text
        assertEquals("111221", this.getLevels("\u05D0\u05D1 12\u05D2", true, true));
        // The direction of the paragraph comes from the first letter
        assertEquals("1122", this.getLevels("\u05D0 ab", true, true));
        assertEquals("1000", this.getLevels("\u05D0 ab", false, true));
        // Brackets have the direction of what's inside of them and in front of them
        assertEquals("100000", this.getLevels("\u05D0(ab)c", false, true));
        assertEquals("111112", this.getLevels("\u05D0(\u05D1!)a", true, true));
    }

    @Test
    void ordersLines() {
        assertEquals("ab \u05D2\u05D1\u05D0 c", this.getVisualText("ab \u05D0\u05D1\u05D2 c", false));
        assertEquals("!ab \u05D1\u05D0", this.getVisualText("\u05D0\u05D1 ab!", true));
        assertEquals("12 \u05D0", this.getVisualText("\u05D0 12", true));
        // Spaces at the end of a line don't move
        assertEquals("\u05D1\u05D0  ", this.getVisualText("\u05D0\u05D1  ", false));
        assertEquals("cba", this.getVisualText("\u202Eabc", false).replace("\u202E", ""));
    }

    @Test
    void agreesWithJava() {
        int[] characters = "ab1 2,.+\u05D0\u05D1\u0627\u0628\u0661%\u0301(-)\u202A\u202B\u202D\u202E\u202C\n".codePoints().filter(c -> c != '\n').toArray();
        Random random = new Random(1);
        for (int round = 0; round < 3000; round++) {
            int[] codepoints = random.ints(1 + random.nextInt(24), 0, characters.length).map(i -> characters[i]).toArray();
            String text = new String(codepoints, 0, codepoints.length);
            Bidi expected = new Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
            byte[] levels = new byte[codepoints.length];
            assertEquals(expected.getBaseLevel(), this.bidi.getLevels(codepoints, 0, codepoints.length, true, true, levels));
            // Java simplifies text that only has one direction
            if (!expected.isMixed()) continue;
            for (int i = 0; i < codepoints.length; i++) {
                // The characters that change the direction are invisible, so their own level doesn't matter
                if (codepoints[i] < 0x202A || codepoints[i] > 0x202E) assertEquals(expected.getLevelAt(i), levels[i], text + " at " + i);
            }
        }
    }

    @Test
    void resolvesScripts() {
        int[] codepoints = "(a, \u0431\u0301 \u05D01\u3042\u30FC.".codePoints().toArray();
        Character.UnicodeScript[] scripts = new Character.UnicodeScript[codepoints.length];
        BidiText.resolveScripts(codepoints, 0, codepoints.length, scripts);
        StringBuilder result = new StringBuilder();
        for (Character.UnicodeScript script : scripts) result.append(script.name().charAt(0));
        // Latin, Cyrillic, Hebrew and Hiragana
        assertEquals("LLLLCCCHHHHH", result.toString());
    }

}
