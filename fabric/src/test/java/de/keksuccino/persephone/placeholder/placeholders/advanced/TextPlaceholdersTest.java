package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.placeholders.Placeholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The placeholders that change a text.
 */
class TextPlaceholdersTest {

    /**
     * @param namesAndValues Values that are NULL are missing in the placeholder.
     */
    private static String replace(Placeholder placeholder, String... namesAndValues) {
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of(placeholder.getIdentifier());
        for (int i = 0; i < namesAndValues.length; i += 2) {
            if (namesAndValues[i + 1] != null) dps.values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return placeholder.getReplacementFor(dps);
    }

    private static String convertCase(Placeholder placeholder, String text) {
        return replace(placeholder, "text", text);
    }

    // ---------------------------------------- Case ----------------------------------------

    @Test
    void casesKeepFormattingCodes() {
        assertEquals("&aSTEVE &r§lX", convertCase(Placeholders.UPPERCASE_TEXT, "&aSteve &r§lx"));
        assertEquals("&ahello §lworld", convertCase(Placeholders.LOWERCASE_TEXT, "&aHELLO §lWORLD"));
        assertEquals("&aHello §lBig World", convertCase(Placeholders.TITLE_CASE_TEXT, "&ahello §lbig world"));
        assertEquals("&aHello. §lWorld", convertCase(Placeholders.SENTENCE_CASE_TEXT, "&aHELLO. §lWORLD"));
        assertEquals("&ahElLo", convertCase(Placeholders.ALTERNATING_CASE_TEXT, "&aHello"));
        assertEquals("&ahELLO", convertCase(Placeholders.TOGGLE_CASE_TEXT, "&aHello"));
        assertEquals("hello_world", convertCase(Placeholders.SNAKE_CASE_TEXT, "&aHello World"));
        assertEquals("tims-world", convertCase(Placeholders.KEBAB_CASE_TEXT, "§lTim's World"));
        assertNull(convertCase(Placeholders.UPPERCASE_TEXT, null));
    }

    @Test
    void casesKeepLineBreaks() {
        assertEquals("ONE%n%TWO%n%", convertCase(Placeholders.UPPERCASE_TEXT, "one%n%two%n%"));
        assertEquals("One%n%Two", convertCase(Placeholders.TITLE_CASE_TEXT, "one%n%two"));
        assertEquals("One%n%two.%n%Three", convertCase(Placeholders.SENTENCE_CASE_TEXT, "one%n%two.%n%three"));
        assertEquals("oNe%n%TwO", convertCase(Placeholders.ALTERNATING_CASE_TEXT, "one%n%two"));
        assertEquals("ONE%n%tWO", convertCase(Placeholders.TOGGLE_CASE_TEXT, "one%n%Two"));
    }

    // ---------------------------------------- Parts ----------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"abcdef,1,2,bcd", "abcdef,0,0,abcdef", "abcdef,2,null,cdef", "abcdef,null,2,abcd", "abcdef,abc,-3,abcdef", "abcdef,' 1 ',0,bcdef", "abcdef,3,3,''", "abcdef,2147483647,2147483647,''", "'',0,0,''", "null,1,1,null"})
    void cropping(String text, String start, String end, String expected) {
        assertEquals(expected, replace(Placeholders.CROP_TEXT, "text", text, "remove_from_start", start, "remove_from_end", end));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"a b c,' ',null,0,a", "a b c,' ',null,2,c", "a b c,' ',2,1,b c", "a b c,' ',-1,1,b", "a1b22c,[0-9]+,null,2,c",
            "a b,' ',2,2,''", "a b,' ',null,5,''", "abc,' ',5,1,''", "null,' ',2,5,''",
            "a b,' ',null,null,null", "a b,' ',null,-1,null", "null,' ',null,0,null", "a b,null,null,0,null", "a b,(,null,0,null"})
    void splitting(String input, String regex, String maxParts, String index, String expected) {
        assertEquals(expected, replace(Placeholders.SPLIT_TEXT, "input", input, "regex", regex, "max_parts", maxParts, "split_index", index));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", delimiter = '|', value = {"1|1:one,2:two|none|one", "2|' 1 : one , 2 : two words '|none|two words", "3|1:one,2:two|none|none", "3|1:one|null|null", "''|:empty|none|empty", "1|1:first,1:second|none|first",
            "web|web:https://example.com:80/a,b:c|none|https://example.com:80/a", "1|1:,2:two|none|''", "1|1,1:one|none|one", "1|''|none|none", "null|1:one|none|null", "1|null|none|null"})
    void switchCase(String value, String cases, String fallback, String expected) {
        assertEquals(expected, replace(Placeholders.SWITCH_CASE, "value", value, "cases", cases, "default", fallback));
    }

    // ---------------------------------------- Replacing ----------------------------------------

    @Test
    void replacingPlainText() {
        assertEquals("b.b.", replace(Placeholders.REPLACE_TEXT, "text", "a.a.", "search", "a", "replacement", "b"));
        assertEquals("b.a.", replace(Placeholders.REPLACE_TEXT, "text", "a.a.", "search", "a", "replacement", "b", "replace_all", "false"));
        assertEquals("aa", replace(Placeholders.REPLACE_TEXT, "text", "a.a.", "search", "."));
        assertEquals("a.a.", replace(Placeholders.REPLACE_TEXT, "text", "a.a.", "search", "x", "replacement", "b", "replace_all", "false"));
        assertEquals("", replace(Placeholders.REPLACE_TEXT, "text", "a"));
        assertEquals("", replace(Placeholders.REPLACE_TEXT, "search", "a"));
    }

    @Test
    void onlySyntaxCharactersNeedNoBackslashAfterReplacing() {
        assertEquals("{x} \"\\", replace(Placeholders.REPLACE_TEXT, "text", "abcd", "search", "abcd", "replacement", "\\{x\\} \\\"\\\\"));
        assertEquals("C:\\new", replace(Placeholders.REPLACE_TEXT, "text", "a", "search", "a", "replacement", "C:\\new"));
        assertEquals("\\", replace(Placeholders.REPLACE_TEXT, "text", "a", "search", "a", "replacement", "\\"));
        assertEquals("x", replace(Placeholders.REPLACE_TEXT, "text", "{", "search", "\\{", "replacement", "x"));
    }

    @Test
    void replacingWithRegularExpressions() {
        assertEquals("<1>-<2>", replace(Placeholders.REPLACE_TEXT, "text", "1-2", "search", "(\\d)", "replacement", "<$1>", "use_regex", "true"));
        assertEquals("<1>-2", replace(Placeholders.REPLACE_TEXT, "text", "1-2", "search", "(\\d)", "replacement", "<$1>", "use_regex", "true", "replace_all", "false"));
        assertEquals("1-2", replace(Placeholders.REPLACE_TEXT, "text", "1-2", "search", "(", "use_regex", "true"));
        assertEquals("1-2", replace(Placeholders.REPLACE_TEXT, "text", "1-2", "search", "\\d", "replacement", "$7", "use_regex", "true"));
    }

    // ---------------------------------------- Other ----------------------------------------

    @Test
    void base64() {
        assertEquals("w6QgYg==", replace(Placeholders.BASE64_ENCODE, "text", "ä b"));
        assertEquals("ä b", replace(Placeholders.BASE64_DECODE, "value", "w6QgYg=="));
        assertEquals("text", replace(Placeholders.BASE64_DECODE, "text", "dGV4dA==", "value", "w6QgYg=="));
        assertNull(replace(Placeholders.BASE64_DECODE, "text", "%%%"));
        assertNull(replace(Placeholders.BASE64_ENCODE));
    }

    @Test
    void stringify() {
        assertEquals("\\{\\\"a\\\"\\}", replace(Placeholders.STRINGIFY, "text", "{\"a\"}"));
        assertNull(replace(Placeholders.STRINGIFY));
    }

}
