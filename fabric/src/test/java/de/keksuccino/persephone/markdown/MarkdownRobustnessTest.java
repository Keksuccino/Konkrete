package de.keksuccino.persephone.markdown;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Duration;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Texts can come from servers and other players, so nothing in them is allowed to freeze or crash the game.
 */
class MarkdownRobustnessTest {

    private static final int LONG_TEXT = 200_000;
    /** The parser needs a few milliseconds for a long text. If the time grew with the square of the length, it would need much longer than this, even on a fast and idle computer. */
    private static final Duration TIME_LIMIT = Duration.ofSeconds(10L);

    /**
     * Most of these are markers that never get closed, so every single one of them looks for its end.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "word ", " ", "\\", "\n", "*a _b ~c **d ~~e ++f `g ", "* ", "a * b **c** ", "``a ", "```\na\n", "```a\n", "``` ", "%!!a%b ", "%#f00%a ", "%!!%#%", "[", "[a ", "[a](b ", "[a](b(c ", "[![a](b ", "![a](b)\n", "[a `b](c) d` ", "[a ;;b](c) d;; ",
            ";;a ;b ", ";;;\n", "^^^\na\n|||\nb\n", "# a\n\n", "> a\n>\n\n", "> [!NOTE]\n", "- a\n  - b\n", "1. a\n", "+ ", "---\n", "| a ", "| --- ", "| a | b |\n|---|---|\n", "| ;; | ``` |\n|---|---|\n", "|", "§c&l§r", "§", "___", "__a", "+++",
            "一二三、", "「", "。", "a", "🙂", "\uD83D", "\u200D", "\u0000"
    })
    void longTextsNeedNoLongTime(String repeated) {
        String text = repeated.repeat(LONG_TEXT / repeated.length());
        assertTimeoutPreemptively(TIME_LIMIT, () -> {
            MarkdownRenderer renderer = new MarkdownTestFont().renderer(text, 200).setExtensions(MarkdownExtensions.ALL);
            renderer.refresh(true);
            assertTrue(Float.isFinite(renderer.getHeight()));
            MarkdownParser.parse(text, MarkdownExtensions.ALL).toComponent();
        });
    }

    @Test
    void randomCharactersNeverFail() {
        String characters = "\n\n\n  **__~~++``;;||^^##>>--[]()!%%##§§&&\\\\ab1.:$一、\uD83D\uDE42\uD83D\t\r";
        Random random = new Random(1L);
        MarkdownRenderer renderer = new MarkdownTestFont().renderer("", 0).setExtensions(MarkdownExtensions.ALL);
        for (int round = 0; round < 5000; round++) {
            StringBuilder text = new StringBuilder();
            for (int i = random.nextInt(80); i > 0; i--) text.append(characters.charAt(random.nextInt(characters.length())));
            renderer.setText(text.toString()).setWidth(random.nextInt(150)).refresh(true);
            assertTrue(Float.isFinite(renderer.getWidth()) && Float.isFinite(renderer.getHeight()));
            for (MarkdownTextFragment fragment : renderer.fragments) fragment.getRenderComponent();
            MarkdownParser.parse(text.toString()).toPlainText();
        }
    }

}
