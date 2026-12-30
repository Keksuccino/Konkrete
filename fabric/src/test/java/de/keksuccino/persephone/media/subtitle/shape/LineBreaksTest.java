package de.keksuccino.persephone.media.subtitle.shape;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * All texts have a | at every place where a line can end.
 */
class LineBreaksTest {

    private final LineBreaks breaks = new LineBreaks();

    private String split(String text) {
        int[] characters = text.codePoints().toArray();
        boolean[] ends = new boolean[characters.length];
        // The array can have anything in it before
        Arrays.fill(ends, true);
        this.breaks.find(characters, characters.length, ends);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < characters.length; i++) {
            result.appendCodePoint(characters[i]);
            if (ends[i]) result.append('|');
        }
        return result.toString();
    }

    private void check(String expected) {
        assertEquals(expected + "|", this.split(expected.replace("|", "")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "at |12:30 |or |3.14", "the |U.S.A. |and |e.g. |v1.2.3", "costs |$100.50 |or |1,000,000 |€", "$(12.35) |and |(12)¢", "50 |°C |is |100 |km/h", "5,5% |and |1/2", "-5 |degrees", "2020-2024",
            "www.example.com |or |file.txt", "a |b   |c", "person(s) |and |(all) |[them]", "well-|known |and/or", "wait…|what? |no...", "non\u00A0breaking\u202Fspace", "What?! |Oui !", "C++ |and |C#", "- |Hello. |-Hi!",
            "word|—|word", "soft\u00AD|hyphen", "zero\u200B|width", "漢\u2060字"
    })
    void keepsTogetherWhatBelongsTogether(String text) {
        this.check(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "he |said |\"hello\" |to", "to |«vous» |and |“you”", "„so“ |und |»so«", "他|说：|“你|好”|然|后", "‘ok’ |she |said"
    })
    void quotationMarksStayAtTheirText(String text) {
        this.check(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // No line starts with punctuation or a small kana, and none ends with an opening bracket
            "こ|れ|は|「テ|ス|ト」|で|す。|待っ|て…|とー", "你|好！|（测|试）|￥100|或|50％", "안|녕|하|세|요! |(웃|음)", "English|混|合|123|で|す", "漢|字|\uD83D\uDE00|\uD83D\uDE00",
            // Thai words come from a dictionary
            "ภาษา|ไทย |123 |บาท", "Привет, |100 |км/ч", "שלום, |עולם", "नमस्ते, |आप"
    })
    void knowsOtherScripts(String text) {
        this.check(text);
    }

    @Test
    void marksAndEmojisStayInOnePiece() {
        this.check("e\u0301 |o\u0302");
        // A family, a skin color, two flags, and a key
        this.check("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67|\uD83D\uDC4D\uD83C\uDFFD|\uD83C\uDDE9\uD83C\uDDEA|\uD83C\uDDEB\uD83C\uDDF7|\u2764\uFE0F |1\uFE0F\u20E3");
        // Marks without a letter count as one
        this.check(" |\u0301a");
        // Parts of the same Korean syllable
        this.check("\u1112\u1161\u11AB|\u1100\u1173\u11AF");
        // The signs of a Balinese syllable
        this.check("\u1B13\u1B44\u1B13|\u1B13");
    }

    @Test
    void linesEndAtTheLineBreaksInTheText() {
        this.check("a\n|\n|b\r\n|c\u2028|d \n|(");
    }

    @Test
    void remembersNothingOfTheLastText() {
        this.split("これ".repeat(500));
        assertEquals("", this.split(""));
        assertEquals("a|", this.split("a"));
        assertEquals("(|", this.split("("));
        // Only looks at the start of the arrays
        boolean[] ends = {true, true, true};
        this.breaks.find(new int[] {'a', 'b', ' '}, 2, ends);
        assertArrayEquals(new boolean[] {false, true, true}, ends);
    }

}
