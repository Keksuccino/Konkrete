package de.keksuccino.persephone.media.video.container;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChapterTest {

    /**
     * Every name is its own language tag, and "-" has no language.
     */
    @ParameterizedTest
    @CsvSource({
            "de-DE, ja en de, de", "de-AT, en de-DE, de-DE", "ja-JP, ja en, ja",
            // Without the right language, it's English or the first one
            "fr-FR, de - en ja, en", "fr-FR, de - ja, de", "fr-FR, - de, -", "fr-FR, en-US fr, fr",
            // The right language isn't always enough
            "pt-BR, pt-PT pt-BR, pt-BR", "pt-BR, en pt-PT, pt-PT", "pt-BR, pt-PT pt, pt",
            "zh-CN, zh-Hant zh-Hans, zh-Hans", "zh-TW, zh-Hans zh-Hant, zh-Hant", "zh-HK, zh-CN zh-TW, zh-TW", "zh-CN, zh-TW zh, zh", "zh-TW, en zh, zh"
    })
    void choosesTheNameForTheLanguage(String locale, String languages, String expected) {
        List<Chapter.Name> names = Arrays.stream(languages.split(" ")).map(language -> new Chapter.Name(language, language.equals("-") ? null : language)).toList();
        assertEquals(expected, new Chapter(1, 0, 0, 1, ChapterType.CONTENT, names).getName(Locale.forLanguageTag(locale)));
    }

    @Test
    void chaptersCanHaveNoName() {
        assertNull(new Chapter(1, 0, 0, 1, ChapterType.CONTENT, List.of()).getName(Locale.ENGLISH));
        assertNull(Chapter.of(1.5, " ").getName(Locale.ENGLISH));
        assertEquals(1.5, Chapter.of(1.5, "a").startSeconds());
    }

}
