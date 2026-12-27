package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class TextEscaperTest {

    @Test
    void escapesSpecialCharacters() {
        assertEquals("a\\nb\\r\\t\\\\n", TextEscaper.escape("a\nb\r\t\\n"));
        assertEquals("\\{\\\"a\\\"\\}", TextEscaper.escape("{\"a\"}", "{}\""));
        assertThrows(IllegalArgumentException.class, () -> TextEscaper.escape("a", "{n"));
        assertEquals("a\\😀b😁", TextEscaper.escape("a😀b😁", "😀"));
        String text = new String("nothing \"special\"");
        assertSame(text, TextEscaper.escape(text));
        assertSame(text, TextEscaper.unescape(text));
    }

    @Test
    void unknownEscapesStay() {
        assertEquals("\\q\\1{\\", TextEscaper.unescape("\\q\\1\\{\\"));
    }

    @Test
    void quotesText() {
        assertEquals("\"C:\\\\new \\\"a\\\"\"", TextEscaper.quote("C:\\new \"a\""));
        assertEquals("C:\\new", TextEscaper.unquote("\"C:\\new\""));
        assertEquals("", TextEscaper.unquote("\"\""));
        for (String unquoted : List.of("", "\"", "a", "\"a", "a\"", "\"a\\\"", "\"a\" and \"b\"", "\"a\"b")) assertEquals(unquoted, TextEscaper.unquote(unquoted));
    }

    @Test
    void everythingCanGetReversed() {
        SplittableRandom random = new SplittableRandom(3L);
        for (int i = 0; i < 5_000; i++) {
            String text = TextGenerator.randomText(random, random.nextInt(8), "\\\\nrtu\n\r\t\"{😀");
            assertEquals(text, TextEscaper.unescape(TextEscaper.escape(text)));
            assertEquals(text, TextEscaper.unescape(TextEscaper.escape(text, "{\"")));
            assertEquals(text, TextEscaper.unquote(TextEscaper.quote(text)));
        }
    }

}
