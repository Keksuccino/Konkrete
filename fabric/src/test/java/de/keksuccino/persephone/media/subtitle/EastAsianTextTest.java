package de.keksuccino.persephone.media.subtitle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EastAsianTextTest {

    @ParameterizedTest
    @CsvSource({
            "今日はいい天気ですね, ja",
            "コーヒー, ja",
            "오늘은 날씨가 좋네요, ko",
            "今天天气很好我们出去吧, zh-Hans",
            "今天天氣很好我們出去吧, zh-Hant",
            // Both are possible, and most people write it like this
            "早安, zh-Hans",
            "约翰・史密斯在这里, zh-Hans"})
    void everyLanguageHasItsOwnCharacters(String text, String language) {
        assertEquals(language, guess(text));
    }

    @Test
    void otherTextsHaveNoLanguage() {
        assertNull(guess(""));
        assertNull(guess("Größe, Привет, สวัสดี, ♪ „…“"));
        // Cut off in the middle of a character
        assertNull(EastAsianText.guessLanguage(new byte[]{(byte) 0xE4, (byte) 0xBB}));
    }

    @Test
    void songsAndSignsInAnotherLanguageDoNotCount() {
        String chinese = "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\an8}我們走吧\r\n";
        String japanese = "Dialogue: 0,0:00:01.00,0:00:02.00,Song,,0,0,0,,{\\k20}空{\\k30}を{\\k20}見\r\n";
        assertEquals("zh-Hant", guess(chinese.repeat(300) + japanese.repeat(80)));
        // Some Japanese lines only have Chinese characters
        assertEquals("ja", guess(japanese.repeat(300) + "了解\n".repeat(30)));
        assertNull(guess("Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Hallo\n".repeat(50) + "Dialogue: 0,0:00:01.00,0:00:02.00,Sign,,0,0,0,,学校\n"));
        // Fonts inside of a script don't make it less Chinese
        assertEquals("zh-Hant", guess("M@!3#0A\n".repeat(20_000) + chinese));
        assertEquals("ko", guess("감사합니다\n".repeat(20) + japanese.repeat(10)));
    }

    private static String guess(String text) {
        return EastAsianText.guessLanguage(text.getBytes(StandardCharsets.UTF_8));
    }

}
