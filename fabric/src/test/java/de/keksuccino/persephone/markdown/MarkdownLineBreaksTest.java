package de.keksuccino.persephone.markdown;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarkdownLineBreaksTest {

    /**
     * Every {@code |} is a place where a line may break.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "plain text", "한국어문장", "日|本|語", "カ|タ|カ|ナ", "Minecraft|の|世", "日|本|Minecraft", "約|1000|個", "한국어|日|本",
            "日|本|「（語）」。|次", "日\"本", "が、|き", "きゃ|く", "スー|パ", "¥1|円", "50%|日", "abc　|def", "日　|本", "日 本", "日\t本", "日|……|本"
    })
    void breaksWhereTypographyAllowsIt(String marked) {
        String text = marked.replace("|", "");
        StringBuilder actual = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            if (MarkdownLineBreaks.next(text, i, i + 1) == i) actual.append('|');
            actual.append(text.charAt(i));
        }
        assertEquals(marked, actual.toString());
    }

    @Test
    void searchesInBothDirections() {
        String text = "ab日本cd";
        assertEquals(2, MarkdownLineBreaks.next(text, 1, text.length()));
        assertEquals(-1, MarkdownLineBreaks.next(text, 5, text.length()));
        assertEquals(4, MarkdownLineBreaks.previous(text, 5, 0));
        assertEquals(-1, MarkdownLineBreaks.previous(text, 5, 4));
    }

}
