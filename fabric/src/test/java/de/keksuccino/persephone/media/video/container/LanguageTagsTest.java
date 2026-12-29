package de.keksuccino.persephone.media.video.container;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LanguageTagsTest {

    @ParameterizedTest
    @CsvSource({
            // Some languages have two codes with three letters
            "ger, de", "deu, de", "jpn, ja", "fre, fr", "chi, zh", "slo, sk",
            // Java uses outdated codes for these two
            "heb, he", "ind, id",
            "de, de", "pt-BR, pt-BR", "por-br, pt-BR", "zh_hans_CN, zh-Hans-CN",
            // Languages without a code with two letters
            "yue, yue", "mul, mul",
            "und,", "'',", "???,"
    })
    void turnsLanguageCodesIntoShortTags(String code, String tag) {
        assertEquals(tag, LanguageTags.normalize(code));
    }

}
