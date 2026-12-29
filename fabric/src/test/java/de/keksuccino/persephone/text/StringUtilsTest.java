package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StringUtilsTest {

    @Test
    void handlesMissingText() {
        for (String blank : new String[]{null, "", " \n\t"}) {
            assertTrue(StringUtils.isBlank(blank));
            assertNull(StringUtils.nullIfBlank(blank));
            assertEquals("fallback", StringUtils.defaultIfBlank(blank, "fallback"));
        }
        assertFalse(StringUtils.isBlank(" a "));
        assertEquals(" a ", StringUtils.nullIfBlank(" a "));
        assertEquals(" a ", StringUtils.defaultIfBlank(" a ", "fallback"));
        assertNull(StringUtils.stripToNull(null));
        assertNull(StringUtils.stripToNull(" \n"));
        assertEquals("a b", StringUtils.stripToNull(" a b\n"));
        assertEquals("", StringUtils.emptyIfNull(null));
        assertEquals(" ", StringUtils.emptyIfNull(" "));
    }

    @Test
    void ignoresCase() {
        assertTrue(StringUtils.containsIgnoreCase("Hello World", "O wOR"));
        assertTrue(StringUtils.containsIgnoreCase("ÄPFEL", "äpfel"));
        assertTrue(StringUtils.containsIgnoreCase("abc", ""));
        assertFalse(StringUtils.containsIgnoreCase("Hello", "hello!"));
        assertTrue(StringUtils.startsWithIgnoreCase("HTTPS://x", "https://"));
        assertFalse(StringUtils.startsWithIgnoreCase("ht", "https://"));
        assertTrue(StringUtils.endsWithIgnoreCase("image.PNG", ".png"));
        assertFalse(StringUtils.endsWithIgnoreCase("ng", ".png"));
        assertEquals(4, StringUtils.indexOfIgnoreCase("abc ABC", "Abc", 1));
        assertEquals(0, StringUtils.indexOfIgnoreCase("abc ABC", "Abc", -5));
        assertEquals(-1, StringUtils.indexOfIgnoreCase("abc", "abc", 1));
        assertEquals("abc".indexOf("", 10), StringUtils.indexOfIgnoreCase("abc", "", 10));
    }

    @Test
    void changesPrefixesAndSuffixes() {
        assertEquals("path", StringUtils.removePrefix("/path", "/"));
        assertEquals("/path", StringUtils.removePrefix("//path", "/"));
        assertEquals("path", StringUtils.removePrefix("path", "/"));
        assertEquals("a", StringUtils.removeSuffix("a.txt", ".txt"));
        assertEquals("a.txt", StringUtils.removeSuffix("a.txt", ".png"));
        assertEquals("path/", StringUtils.removeRepeatedPrefix("///path/", "/"));
        assertEquals("/path", StringUtils.removeRepeatedSuffix("/path///", "/"));
        assertEquals("", StringUtils.removeRepeatedPrefix("///", "/"));
        assertEquals("", StringUtils.removeRepeatedSuffix("///", "/"));
        assertEquals("c", StringUtils.removePrefix("abc", "ab"));
        assertEquals("a", StringUtils.removeSuffix("abc", "bc"));
        assertEquals("a", StringUtils.removeRepeatedPrefix("../../a", "../"));
        assertEquals("a", StringUtils.removeRepeatedSuffix("a%n%%n%", "%n%"));
        assertEquals("a", StringUtils.removeRepeatedPrefix("a", ""));
        assertEquals("a", StringUtils.removeRepeatedSuffix("a", ""));
        assertEquals("#fff", StringUtils.ensurePrefix("fff", "#"));
        assertEquals("#fff", StringUtils.ensurePrefix("#fff", "#"));
        assertEquals("dir/", StringUtils.ensureSuffix("dir", "/"));
        assertEquals("dir/", StringUtils.ensureSuffix("dir/", "/"));
    }

    @Test
    void getsPartsAroundMarkers() {
        assertEquals("a", StringUtils.before("a:b:c", ":"));
        assertEquals("a:b", StringUtils.beforeLast("a:b:c", ":"));
        assertEquals("b:c", StringUtils.after("a:b:c", ":"));
        assertEquals("c", StringUtils.afterLast("a:b:c", ":"));
        assertEquals("b||c", StringUtils.after("a||b||c", "||"));
        assertEquals("c", StringUtils.afterLast("a||b||c", "||"));
        assertEquals("", StringUtils.after("a:", ":"));
        assertNull(StringUtils.before("abc", ":"));
        assertNull(StringUtils.beforeLast("abc", ":"));
        assertNull(StringUtils.after("abc", ":"));
        assertNull(StringUtils.afterLast("abc", ":"));
        assertEquals("abc", StringUtils.between("x][group:abc][mode:and]", "[group:", "]"));
        assertEquals("", StringUtils.between("()", "(", ")"));
        assertNull(StringUtils.between("[group:abc", "[group:", "]"));
        assertNull(StringUtils.between("abc]", "[group:", "]"));
        assertEquals(List.of("a", "", "b"), StringUtils.allBetween("%a% %% x %b% %c", "%", "%"));
        assertEquals(List.of("a", "b"), StringUtils.allBetween("{{a}}{{b}}", "{{", "}}"));
        assertEquals(List.of(), StringUtils.allBetween("a", "(", ")"));
        assertThrows(IllegalArgumentException.class, () -> StringUtils.allBetween("a", "", ""));
    }

    @Test
    void parsesBooleans() {
        for (boolean fallback : new boolean[] {true, false}) {
            assertTrue(StringUtils.parseBoolean(" True\n", fallback));
            assertFalse(StringUtils.parseBoolean("FALSE", fallback));
            assertEquals(fallback, StringUtils.parseBoolean("1", fallback));
            assertEquals(fallback, StringUtils.parseBoolean("", fallback));
            assertEquals(fallback, StringUtils.parseBoolean(null, fallback));
        }
    }

    @Test
    void replacesPlainText() {
        assertEquals("$1.b.c", StringUtils.replaceFirst("a.b.c", "a", "$1"));
        assertEquals("a.b$c", StringUtils.replaceLast("a.b.c", ".", "$"));
        assertEquals("x and && c", StringUtils.replaceFirst("a and && c", "a", "x"));
        assertEquals("a - b && c", StringUtils.replaceFirst("a && b && c", "&&", "-"));
        assertEquals("a && b - c", StringUtils.replaceLast("a && b && c", "&&", "-"));
        assertEquals("abc", StringUtils.replaceFirst("abc", "x", "y"));
        assertEquals("abc", StringUtils.replaceLast("abc", "", "y"));
        assertEquals("x-x-c", StringUtils.replaceIgnoreCase("Ab-aB-c", "AB", "x"));
        assertEquals("abab!", StringUtils.replaceIgnoreCase("AB!", "ab", "abab"));
        assertEquals("abc", StringUtils.replaceIgnoreCase("abc", "", "x"));
        assertEquals(2, StringUtils.countMatches("a.b.c", "."));
        assertEquals(1, StringUtils.countMatches("aaa", "aa"));
        assertEquals(0, StringUtils.countMatches("abc", ""));
    }

    @Test
    void removesAllWhitespace() {
        assertEquals("abc", StringUtils.removeWhitespace(" a\tb \n c "));
        assertEquals("", StringUtils.removeWhitespace(" \r\n"));
        String text = "abc";
        assertSame(text, StringUtils.removeWhitespace(text));
    }

    @Test
    void replacesEverythingExceptSomeCharacters() {
        assertEquals("** ********", StringUtils.replaceAllExcept("my password", "*", " "));
        assertEquals("*a", StringUtils.replaceAllExcept("😀a", "*", "a"));
        assertEquals("😀*", StringUtils.replaceAllExcept("😀a", "*", "😀"));
        assertEquals("12", StringUtils.replaceAllExcept("a1b2", "", "0123456789"));
    }

}
