package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class TextCleanerTest {

    @Test
    void collapsesWhitespace() {
        assertEquals("a b c d", TextCleaner.collapseWhitespace(" \t a \r\n\n b\u00A0c\u3000 d "));
        assertEquals("", TextCleaner.collapseWhitespace(" \n "));
    }

    @Test
    void removesInvisibleCharacters() {
        assertEquals("name", TextCleaner.removeInvisibleCharacters("\uFEFFn\u200Ba\u202Em\u0000e\u001B\u007F\u00AD\u2066"));
        assertEquals("ab", TextCleaner.removeInvisibleCharacters("a\uD83Db\uDE00"));
        assertEquals("", TextCleaner.removeInvisibleCharacters("\u061C\u180E\u200E\u200F\u0080\u009F\u2060\u2064\u206F\u3164\uFFA0"));
        String text = new String("Line 1\r\n\tLine 2 👨‍👩‍👧 ❤️ äß中");
        assertSame(text, TextCleaner.removeInvisibleCharacters(text));
    }

    @ParameterizedTest
    @CsvSource({"Crème Brûlée,Creme Brulee", "Straße ẞ,Strasse SS", "Łódź,Lodz", "Ærøskøbing,AEroskobing", "Tiếng Việt,Tieng Viet", "İstanbul ığdır,Istanbul igdir", "Καλημέρα,Καλημερα", "é,e", "ﬁle Ŋorth Əliyev,file North Eliyev"})
    void removesAccents(String text, String expected) {
        assertEquals(expected, TextCleaner.removeAccents(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain", "Мой йогурт", "がぎぐ", "한국어", "हिन्दी", "❤️ 1️⃣"})
    void keepsLettersOfOtherLanguages(String text) {
        assertSame(text, TextCleaner.removeAccents(text));
        assertEquals("e " + text, TextCleaner.removeAccents("é " + text));
    }

    @Test
    void createsSlugs() {
        assertEquals("tims_creme_brulee", TextCleaner.toSlug(" Tim's Crème--Brûlée! "));
        assertEquals("version-2-0", TextCleaner.toSlug("Version 2.0", '-'));
        assertEquals("red_text", TextCleaner.toSlug("§cRed §lText"));
        assertEquals("id", TextCleaner.toSlug("ID"));
        assertEquals("", TextCleaner.toSlug("中文 !"));
    }

}
