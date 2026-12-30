package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.stream.Collectors;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What the shapers of the scripts do with the text. The fonts have the characters of the test and only one lookup that does nothing, because the shapers also look at which scripts a font supports.
 */
class ScriptShaperTest {

    private static final byte[] NOTHING = lookup(1, 0, shorts(1, 6, 0), coverage());

    /**
     * @return The glyphs from left to right as characters. Everything without one is the number of the glyph.
     */
    private static String shape(TinyFont font, String characters, String text) {
        int[] codepoints = characters.codePoints().toArray();
        return Arrays.stream(font.getGlyphs(text).split(" ")).mapToInt(Integer::parseInt).mapToObj(glyph -> (glyph == 0 || glyph > codepoints.length) ? String.valueOf(glyph) : Character.toString(codepoints[glyph - 1])).collect(Collectors.joining());
    }

    private static String shape(String characters, String script, String text) {
        TinyFont font = new TinyFont(characters, 0);
        if (script != null) font.layout("GSUB", script, new String[] {"liga 0"}, NOTHING);
        return shape(font, characters, text);
    }

    @Test
    void joinsArabicLettersWithoutHelpOfFont() {
        // Isolated, final, initial and medial beh, isolated and final alef, isolated and final lam with alef, isolated beh and alef
        String characters = "\uFE8F\uFE90\uFE91\uFE92\uFE8D\uFE8E\uFEFB\uFEFC\uFEDF\uFEE0\u0628\u0627\u0644 ";
        assertEquals("\uFE8F", shape(characters, null, "\u0628"));
        assertEquals("\uFE90\uFE92\uFE91", shape(characters, null, "\u0628\u0628\u0628"));
        // Alef doesn't join the next letter
        assertEquals("\uFE8F\uFE8E\uFE91", shape(characters, null, "\u0628\u0627\u0628"));
        assertEquals("\uFEFB", shape(characters, null, "\u0644\u0627"));
        assertEquals("\uFEFC\uFE91", shape(characters, null, "\u0628\u0644\u0627"));
        // A non-joiner separates them, and a joiner makes them look as if there was another letter
        assertEquals("\uFE8F \uFE8F", shape(characters, null, "\u0628\u200C\u0628"));
        assertEquals(" \uFE91", shape(characters, null, "\u0628\u200D"));
    }

    @Test
    void choosesArabicForms() {
        // Forms with features: glyph 3 is the final beh, 4 the initial, and 5 the medial one
        String[] features = {"fina 0", "init 1", "medi 2"};
        TinyFont font = new TinyFont("\u0628\u064E", 3).layout("GSUB", "arab", features, lookup(1, 0, shorts(1, 6, 2), coverage(1)), lookup(1, 0, shorts(1, 6, 3), coverage(1)), lookup(1, 0, shorts(1, 6, 4), coverage(1)));
        assertEquals("1", font.getGlyphs("\u0628"));
        assertEquals("3 5 4", font.getGlyphs("\u0628\u0628\u0628"));
        // Marks don't separate letters
        assertEquals("3 2 4", font.getGlyphs("\u0628\u064E\u0628"));
    }

    @Test
    void ordersMarks() {
        // A hamza above belongs to the letter, so the vowel comes behind it. In Hebrew, a meteg goes between two vowels. The result goes from left to right
        assertEquals("\u064E\u0654\u0628", shape("\u0628\u064E\u0654", "arab", "\u0628\u064E\u0654"));
        assertEquals("\u05B0\u05BD\u05B7\u05D0", shape("\u05D0\u05B7\u05B0\u05BD", "hebr", "\u05D0\u05B7\u05B0\u05BD"));
    }

    @Test
    void composesHebrewLetters() {
        // Shin with its dot, and bet with dagesh. Fonts without GPOS often have them as one glyph
        String characters = "\u05E9\u05C1\uFB2A\u05D1\u05BC\uFB31";
        assertEquals("\uFB2A", shape(characters, null, "\u05E9\u05C1"));
        assertEquals("\uFB31\uFB2A", shape(characters, null, "\u05E9\u05C1\u05D1\u05BC"));
    }

    @Test
    void splitsThaiVowel() {
        // The vowel am consists of a ring, which goes in front of the tone mark, and aa
        String characters = "\u0E01\u0E33\u0E4D\u0E32\u0E49";
        assertEquals("\u0E01\u0E4D\u0E32", shape(characters, "thai", "\u0E01\u0E33"));
        assertEquals("\u0E01\u0E4D\u0E49\u0E32", shape(characters, "thai", "\u0E01\u0E49\u0E33"));
    }

    @Test
    void replacesThaiMarksWithoutHelpOfFont() {
        // A tone mark on a normal consonant, on a tall one, and above a vowel, with the private characters of Windows fonts
        String characters = "\u0E01\u0E1B\u0E48\u0E34\uF70A\uF705";
        assertEquals("\u0E01\uF70A", shape(characters, null, "\u0E01\u0E48"));
        assertEquals("\u0E1B\uF705", shape(characters, null, "\u0E1B\u0E48"));
        assertEquals("\u0E01\u0E34\u0E48", shape(characters, null, "\u0E01\u0E34\u0E48"));
    }

    @Test
    void buildsHangulSyllables() {
        // Hieut, a and nieun, the syllables ha and han
        String jamos = "\u1112\u1161\u11AB";
        assertEquals("\uD55C", shape(jamos + "\uD558\uD55C", null, jamos));
        assertEquals("\uD55C", shape(jamos + "\uD558\uD55C", null, "\uD558\u11AB"));
        // Without the syllables, the font has to combine the parts
        assertEquals(jamos, shape(jamos, null, "\uD55C"));
        // Tone marks stand in front of the syllable
        assertEquals("\u302E\uD55C", shape("\uD55C\u302E", null, "\uD55C\u302E"));
    }

    @Test
    void ordersIndicSyllables() {
        // Ka, ssa, virama, i, aa, ra, candrabindu
        String characters = "\u0915\u0937\u094D\u093F\u093E\u0930\u0901\u25CC\u0905";
        assertEquals("\u093F\u0915", shape(characters, "dev2", "\u0915\u093F"));
        // Without a form for it, the virama stays visible, and the vowel sign goes behind it
        assertEquals("\u0915\u094D\u093F\u0937", shape(characters, "dev2", "\u0915\u094D\u0937\u093F"));
        assertEquals("\u0915\u093E\u0901", shape(characters, "dev2", "\u0915\u093E\u0901"));
        // Marks without a letter get a circle, also if the vowel sign makes another vowel out of a letter
        assertEquals("\u093F\u25CC", shape(characters, "dev2", "\u093F"));
        assertEquals("\u0905\u25CC\u093E", shape(characters, "dev2", "\u0905\u093E"));
        // Fonts that don't know the script keep the order of the text
        assertEquals("\u0915\u093F", shape(characters, "DFLT", "\u0915\u093F"));
    }

    /** The expected orders are the ones of HarfBuzz. */
    @Test
    void usesRulesThatIndicFontsAreMadeFor() {
        // Two vowel signs without a letter, the second one goes in front of its letter. Only the third version of the rules makes two syllables out of them, so both get a circle
        String characters = "\u0915\u094D\u0937\u093F\u25CC\u0947";
        assertEquals("\u093F\u25CC\u0947", shape(characters, "deva", "\u0947\u093F"));
        assertEquals("\u093F\u25CC\u0947", shape(characters, "dev2", "\u0947\u093F"));
        assertEquals("\u25CC\u0947\u093F\u25CC", shape(characters, "dev3", "\u0947\u093F"));
        // Normal syllables are the same in all of them
        for (String script : new String[] {"deva", "dev2", "dev3"}) {
            assertEquals("\u0915\u094D\u093F\u0937", shape(characters, script, "\u0915\u094D\u0937\u093F"));
        }
    }

    @Test
    void movesReph() {
        // Ra and virama become the glyph 5, which goes behind everything else
        TinyFont font = new TinyFont("\u0930\u094D\u0915\u093F", 1).layout("GSUB", "dev2", new String[] {"rphf 0"}, lookup(4, 0, shorts(1, 18, 1, 8, 1, 4, 5, 2, 2), coverage(1)));
        assertEquals("3 5", font.getGlyphs("\u0930\u094D\u0915"));
        assertEquals("4 3 5", font.getGlyphs("\u0930\u094D\u0915\u093F"));
        assertEquals("1 2", font.getGlyphs("\u0930\u094D"));
    }

    @Test
    void ordersKhmerSyllables() {
        // Ka, coeng, ro, ta, e, oo (which has a part in front of the base), circle
        String characters = "\u1780\u17D2\u179A\u178F\u17C1\u17C4\u25CC";
        assertEquals("\u17C1\u1780", shape(characters, "khmr", "\u1780\u17C1"));
        assertEquals("\u17C1\u1780\u17C4", shape(characters, "khmr", "\u1780\u17C4"));
        // Coeng and ro go to the start of the syllable, other letters stay
        assertEquals("\u17D2\u179A\u1780", shape(characters, "khmr", "\u1780\u17D2\u179A"));
        assertEquals("\u1780\u17D2\u178F", shape(characters, "khmr", "\u1780\u17D2\u178F"));
        assertEquals("\u17C1\u25CC", shape(characters, "khmr", "\u17C1"));
    }

    @Test
    void ordersMyanmarSyllables() {
        // Ka, nga, asat, virama, medial ra, e, u, anusvara, circle
        String characters = "\u1000\u1004\u103A\u1039\u103C\u1031\u102F\u1036\u25CC\u1084";
        assertEquals("\u1031\u1000", shape(characters, "mym2", "\u1000\u1031"));
        assertEquals("\u1031\u103C\u1000", shape(characters, "mym2", "\u1000\u103C\u1031"));
        assertEquals("\u1084\u1031\u1000", shape(characters, "mym2", "\u1000\u1031\u1084"));
        // A kinzi goes behind its base, and an anusvara in front of the vowel sign below
        assertEquals("\u1000\u1004\u103A\u1039", shape(characters, "mym2", "\u1004\u103A\u1039\u1000"));
        assertEquals("\u1000\u1036\u102F", shape(characters, "mym2", "\u1000\u102F\u1036"));
        assertEquals("\u1031\u25CC", shape(characters, "mym2", "\u1031"));
        // Fonts with the old tag don't want any of that
        assertEquals("\u1000\u1031", shape(characters, "mymr", "\u1000\u1031"));
    }

    @Test
    void ordersSyllablesOfOtherScripts() {
        // Sinhala ka, al-lakuna, e, aa, circle, and o, which consists of e and aa
        String characters = "\u0D9A\u0DCA\u0DD9\u0DCF\u25CC";
        assertEquals("\u0DD9\u0D9A", shape(characters, "sinh", "\u0D9A\u0DD9"));
        assertEquals("\u0DD9\u0D9A\u0DCF", shape(characters, "sinh", "\u0D9A\u0DDC"));
        assertEquals("\u0D9A\u0DCA\u0DD9\u0D9A", shape(characters, "sinh", "\u0D9A\u0DCA\u0D9A\u0DD9"));
        assertEquals("\u0DD9\u25CC", shape(characters, "sinh", "\u0DD9"));
    }

    @Test
    void choosesFormsOfSyllables() {
        // The letter ka of Javanese, and its forms at the start, in the middle and at the end of a word
        String[] features = {"init 0", "medi 1", "fina 2"};
        TinyFont font = new TinyFont("\uA98F ", 3).layout("GSUB", "java", features, lookup(1, 0, shorts(1, 6, 2), coverage(1)), lookup(1, 0, shorts(1, 6, 3), coverage(1)), lookup(1, 0, shorts(1, 6, 4), coverage(1)));
        assertEquals("3 4 4 5 2 1", font.getGlyphs("\uA98F\uA98F\uA98F\uA98F \uA98F"));
    }

    @Test
    void joinsMongolianLetters() {
        String[] features = {"init 0", "fina 1"};
        TinyFont font = new TinyFont("\u182D\u180B\u25CC", 2).layout("GSUB", "mong", features, lookup(1, 0, shorts(1, 6, 3), coverage(1)), lookup(1, 0, shorts(1, 6, 4), coverage(1)));
        assertEquals("4 5", font.getGlyphs("\u182D\u182D"));
        assertEquals("1", font.getGlyphs("\u182D"));
    }

    @Test
    void stretchesSyriacAbbreviation() {
        // The mark is a line above the next letters. The font splits it into a start, a middle that can repeat, and an end
        TinyFont font = new TinyFont("\u070F\u0712", 3).advance(2, 1000).advance(3, 100).advance(4, 200).advance(5, 100);
        font.layout("GSUB", "syrc", new String[] {"stch 0"}, lookup(2, 0, shorts(1, 16, 1, 8, 3, 3, 4, 5), coverage(1)));
        // 800 units are left for the middle, so it's there 4 times
        assertEquals("2+1000 5+0@-1000,0 4+0@-900,0 4+0@-700,0 4+0@-500,0 4+0@-300,0 3+0@-100,0", font.getPositions("\u070F\u0712"));
    }

}
