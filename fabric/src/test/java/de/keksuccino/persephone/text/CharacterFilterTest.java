package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CharacterFilterTest {

    @Test
    void allowsOnlyTheListedCharacters() {
        CharacterFilter filter = CharacterFilter.allowing("ab😀");
        assertEquals("ab😀b", filter.filter("xa-b😀😁b"));
        assertTrue(filter.isAllowed('a'));
        assertTrue(filter.isAllowed("😀".codePointAt(0)));
        assertFalse(filter.isAllowed('c'));
        assertTrue(filter.isAllowed(""));
        assertFalse(CharacterFilter.allowing("").isAllowed("a"));
    }

    @Test
    void forbidsOnlyTheListedCharacters() {
        CharacterFilter filter = CharacterFilter.forbidding("/\\");
        assertEquals("a_b__", filter.replaceForbidden("a/b\\/", "_"));
        assertEquals("ab", filter.without("c").filter("a/bc"));
        assertEquals("a/bc", filter.with("/").filter("a/bc"));
    }

    @Test
    void changesNeverAffectTheOriginalFilter() {
        CharacterFilter filter = CharacterFilter.DIGITS.withRange('a', 'c').without("0").withoutRange('1', '3');
        assertEquals("456789abc", filter.filter("0123456789abcd"));
        assertEquals("0123456789", CharacterFilter.DIGITS.filter("0123456789abcd"));
    }

    @Test
    void returnsAllowedTextWithoutCopyingIt() {
        String text = new String("abc_123.png");
        assertSame(text, CharacterFilter.LOWERCASE_NAME.filter(text));
    }

    @Test
    void presetsFitTheirPurpose() {
        assertTrue(CharacterFilter.INTEGER.isAllowed("-15"));
        assertFalse(CharacterFilter.INTEGER.isAllowed("1.5"));
        assertTrue(CharacterFilter.DECIMAL.isAllowed("+1.5"));
        assertTrue(CharacterFilter.HEX.isAllowed("09afAF"));
        assertFalse(CharacterFilter.HEX.isAllowed("g"));
        assertFalse(CharacterFilter.LOWERCASE_NAME.isAllowed("A"));
        assertFalse(CharacterFilter.NAME.isAllowed("a b"));
        assertTrue(CharacterFilter.NAME.isAllowed("Az_0-9.txt"));
        assertTrue(CharacterFilter.URL.isAllowed("https://user@[::1]:80/a(b)/~c?d=e%20f&g='h'#i!$*+,;"));
        assertFalse(CharacterFilter.URL.isAllowed("\\"));
        assertFalse(CharacterFilter.URL.isAllowed("ä"));
    }

}
