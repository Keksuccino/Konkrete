package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UnicodeClustersTest {

    @ParameterizedTest
    @CsvSource({
            "abc, a|b|c",
            "👨‍👩‍👧x, 👨‍👩‍👧|x",
            // The third flag is missing its second half
            "🇩🇪🇯🇵🇫, 🇩🇪|🇯🇵|🇫",
            "👍🏽👍, 👍🏽|👍",
            "1️⃣2, 1️⃣|2",
            "e\u0301a, e\u0301|a",
            // Korean syllables can also consist of their single letters
            "\u1112\u1161\u11AB\u1100, \u1112\u1161\u11AB|\u1100",
            "🏴\uDB40\uDC67\uDB40\uDC62\uDB40\uDC7F!, 🏴\uDB40\uDC67\uDB40\uDC62\uDB40\uDC7F|!"
    })
    void splitsTextIntoVisibleCharacters(String text, String clusters) {
        assertEquals(List.of(clusters.split("\\|")), split(text));
    }

    @Test
    void lineBreaksNeverBelongToOtherCharacters() {
        assertEquals(List.of("a", "\n", "\u0301"), split("a\n\u0301"));
    }

    @ParameterizedTest
    @CsvSource({
            "a, false",
            "é, false",
            "😀, true",
            "🇩🇪, true",
            "1️⃣, true",
            // Can be both, so the selector behind it decides
            "❤, false",
            "❤️, true",
            "😀\uFE0E, false",
            // Would officially be a normal symbol without a selector
            "🗑, true"
    })
    void findsOutWhatShouldLookLikeAnEmoji(String text, boolean emoji) {
        int[] codepoints = text.codePoints().toArray();
        assertEquals(emoji, UnicodeClusters.isEmoji(codepoints, 0, codepoints.length));
    }

    private static List<String> split(String text) {
        int[] codepoints = text.codePoints().toArray();
        List<String> clusters = new ArrayList<>();
        for (int start = 0; start < codepoints.length; ) {
            int end = UnicodeClusters.findEnd(codepoints, start, codepoints.length);
            clusters.add(new String(codepoints, start, end - start));
            start = end;
        }
        return clusters;
    }

}
