package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextWrappingTest {

    private static final float SIZE = 10.0F;
    private static final float MARGIN = 0.1F;
    private static final String FAMILY = "👨‍👩‍👧";

    private static SmoothFont font;

    @BeforeAll
    static void loadFont() {
        font = TestFonts.font(TestFonts.BASE, TestFonts.JAPANESE, TestFonts.COLOR_EMOJI);
    }

    @Test
    void linesBreakAtSpaces() {
        assertEquals(List.of("alpha beta", "gamma"), wrap("alpha beta   gamma", "alpha beta"));
    }

    @Test
    void longWordsBreakAnywhere() {
        assertEquals(List.of("abcde", "fghij"), wrap("abcdefghij", "abcde"));
        assertEquals(List.of("a", "abcde", "fg"), wrap("a abcdefg", "abcde"));
    }

    @Test
    void emojisNeverBreak() {
        assertEquals(List.of("aa", FAMILY), wrap("aa" + FAMILY, "aa"));
        assertEquals(List.of(FAMILY), wrap(FAMILY, "a"), "every line has at least one character");
    }

    @Test
    void indentationDoesntAddEmptyLines() {
        assertEquals("  ab", wrap("  abcdefgh", "  ab").getFirst());
    }

    @Test
    void japaneseBreaksBetweenCharactersButNotInFrontOfPunctuation() {
        assertEquals(List.of("Hi 日本", "語です"), wrap("Hi 日本語です", "Hi 日本"));
        assertEquals(List.of("日本", "語。"), wrap("日本語。", "日本語"));
    }

    /**
     * Texts often mix them with the punctuation of the keyboard, and no line should start with a closing bracket or end with an opening one.
     *
     * @param places The text with all places where a line can break.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "日|本|語|(ベー|タ)|で|す",
            "你|好!|再|见?|好",
            "中|文,|英|文",
            "エ|ラー:|日|本",
            "送|信|中...",
            "时|间|12:30|分/|秒",
            "成|功|设|置：|abc|（1.5）|中|文",
            "日|本|[中|文]|語",
            "「は|い」|と|言|う、|人。"
    })
    void chineseAndJapaneseOnlyBreakWherePunctuationAllowsIt(String places) {
        String text = places.replace("|", "");
        String[] parts = places.split("\\|");
        Set<Integer> allowed = new HashSet<>();
        int start = 0;
        for (String part : parts) {
            // A line that only has space for this part ends right behind it
            assertEquals(part, wrap(text.substring(start), part).getFirst());
            start += part.length();
            allowed.add(start);
        }
        float longestPart = (float) Arrays.stream(parts).mapToDouble(TextWrappingTest::width).max().orElseThrow();
        for (float maxWidth = longestPart + MARGIN; maxWidth < width(text); maxWidth += 1.0F) {
            SmoothText wrapped = SmoothText.of(font, text, TextSettings.builder().size(SIZE).maxWidth(maxWidth).build());
            for (int line = 1; line < wrapped.getLineCount(); line++) {
                assertTrue(allowed.contains(wrapped.getLineStart(line)), text + " breaks at " + wrapped.getLineStart(line));
            }
        }
    }

    @Test
    void everythingElseOnlyBreaksAtSpaces() {
        String text = "at 12:30 in the U.S.A. it is 25°C, 100% well-known km/h $1,234.50 C++ https://a.com/b-c?d=e 한국어(베타)입니다! (test)";
        float longestWord = (float) Arrays.stream(text.split(" ")).mapToDouble(TextWrappingTest::width).max().orElseThrow();
        for (float maxWidth = longestWord + MARGIN; maxWidth < width(text); maxWidth += 7.0F) {
            assertEquals(text, String.join(" ", SmoothTextRenderer.wrap(font, Component.literal(text), SIZE, maxWidth).stream().map(Component::getString).toList()));
        }
    }

    @Test
    void spacesBetweenJapaneseCharactersDontCountForTheLine() {
        assertEquals(List.of("日本", "語"), wrap("日本 語", "日本"));
        assertEquals(List.of("日本", "語"), wrap("日本\u3000語", "日本"));
    }

    /**
     * These languages have no spaces between their words, so only the dictionaries of the game know where they end.
     */
    @ParameterizedTest
    @CsvSource({
            "ต้องการ|เปิด|ใช้|งาน|ผู้|บรรยาย",
            "ທ່ານ|ຕ້ອງການ|ເປີດ",
            "ដំណើរការ|អ្នកនិទាន|ដែរ",
            "ဖန်|သား|ပြင်|ဖတ်"
    })
    void languagesWithoutSpacesBreakBetweenWords(String words) {
        String text = words.replace("|", "");
        List<Integer> wordStarts = new ArrayList<>();
        for (int i = words.indexOf('|'); i >= 0; i = words.indexOf('|', i + 1)) wordStarts.add(i - wordStarts.size());
        int longestWord = Arrays.stream(words.split("\\|")).mapToInt(String::length).max().orElseThrow();
        for (int characters = longestWord; characters < text.length(); characters++) {
            SmoothText wrapped = SmoothText.of(font, "ab " + text, TextSettings.builder().size(SIZE).maxWidth((characters * TestFonts.MINECRAFT_ADVANCE * SIZE) + MARGIN).build());
            assertTrue(wrapped.getLineCount() > 1);
            for (int line = 1; line < wrapped.getLineCount(); line++) {
                int start = wrapped.getLineStart(line) - 3;
                assertTrue((start == 0) || wordStarts.contains(start), text + " breaks at " + start);
            }
        }
    }

    /**
     * Some texts mark the places where they can break with invisible spaces, which the dictionaries can't know better.
     */
    @Test
    void invisibleSpacesAreGoodPlacesToBreak() {
        for (String word : List.of("ต้องการ", "ដំណើរការ", "abcdefg")) {
            assertEquals(List.of(word + "\u200B", word), wrap(word + "\u200B" + word, word + "a"));
        }
    }

    @Test
    void wordsThatAreTooLongStillBreakAnywhere() {
        assertEquals(List.of("ต้อ", "งกา", "ร"), wrap("ต้องการ", "ต้อ"));
    }

    @Test
    void lineBreaksAndEmptyLinesStay() {
        assertEquals(List.of("a", "", "b"), wrap("a\n\nb", "wwwwwwwwww"));
        assertEquals(List.of(""), wrap("", "a"));
    }

    @Test
    void allLinesFit() {
        // Narrow letters in front of wide ones are the hardest case, because less space gets free when a line breaks behind them
        String text = "i i i WWWW i WW iiii W The quick brown fox jumps over the lazy dog, again and again.";
        for (float maxWidth = 12.0F; maxWidth < 120.0F; maxWidth += 3.7F) {
            for (Component line : SmoothTextRenderer.wrap(font, Component.literal(text), SIZE, maxWidth)) {
                assertTrue(SmoothTextRenderer.getWidth(font, line, SIZE) <= (maxWidth + 0.01F), line.getString() + " in " + maxWidth);
            }
        }
    }

    @Test
    void stylesStay() {
        ClickEvent event = new ClickEvent.OpenUrl(URI.create("https://example.com"));
        Component text = Component.literal("alpha ").append(Component.literal("beta gamma").withStyle(style -> style.withClickEvent(event)));
        List<Component> lines = SmoothTextRenderer.wrap(font, text, SIZE, width("alpha beta") + MARGIN);
        assertEquals(2, lines.size());
        assertEquals(event, lines.getFirst().getSiblings().getLast().getStyle().getClickEvent());
        assertEquals(event, lines.getLast().getStyle().getClickEvent());
    }

    @Test
    void textWithTooManyLinesGetsShortened() {
        TextSettings settings = TextSettings.builder().maxWidth(width("alpha beta…") + MARGIN).maxLines(2).build();
        SmoothText text = SmoothText.of(font, "alpha beta gamma delta epsilon", settings);
        assertEquals(2, text.getLineCount());
        assertTrue(text.isShortened());
        assertTrue(text.getWidth() <= settings.getMaxWidth());
        String lastLine = text.getText().substring(text.getLineStart(1), text.getLineEnd(1));
        // Uses the whole line, not only complete words
        assertTrue(lastLine.startsWith("gamma d"), lastLine);
        assertTrue(width("gamma delta".substring(0, lastLine.length() + 1) + "…") > settings.getMaxWidth());
        assertEquals(width(lastLine + "…"), text.getLineWidth(1), MARGIN);
        assertFalse(SmoothText.of(font, "alpha beta gamma", settings).isShortened());
    }

    @Test
    void singleLinesGetShortened() {
        TextSettings settings = TextSettings.builder().maxWidth(width("alpha…") + MARGIN).maxLines(1).build();
        SmoothText text = SmoothText.of(font, "alpha beta", settings);
        assertEquals(1, text.getLineCount());
        assertEquals("alpha".length(), text.getLineEnd(0));
        // Hidden text also counts if it starts with a new line
        assertTrue(SmoothText.of(font, "a\nb", settings).isShortened());
        // Not even the dots fit
        assertEquals(0.0F, SmoothText.of(font, "alpha", settings.toBuilder().maxWidth(1.0F).build()).getWidth());
    }

    @Test
    void languagesFromRightToLeftWrapInReadingOrder() {
        // The first word has to be in the first line, even though it is on the right side
        Component text = Component.literal("אבגד הוזח");
        float maxWidth = 5.0F * TestFonts.MINECRAFT_ADVANCE * SIZE;
        List<Component> lines = SmoothTextRenderer.wrap(font, text, SIZE, maxWidth);
        assertEquals(List.of("אבגד", "הוזח"), lines.stream().map(Component::getString).toList());
        // Even in text that normally only has one line, wrapping has to add line breaks
        TextSettings settings = TextSettings.builder().maxWidth(maxWidth).multiline(false).build();
        SmoothText wrapped = withRightToLeftLanguage(() -> SmoothText.of(font, text, settings), 2);
        assertEquals(reverse("אבגד") + "\n" + reverse("הוזח"), wrapped.getText());
        withRightToLeftLanguage(() -> SmoothText.of(font, "אבגד\nהוזח", settings.toBuilder().maxWidth(1000.0F).build()), 1);
    }

    @Test
    void languagesFromRightToLeftKeepTheirStartWhenTheyGetShortened() {
        TextSettings settings = TextSettings.builder().maxWidth((3.0F * TestFonts.MINECRAFT_ADVANCE * SIZE) + width("…") + MARGIN).maxLines(1).build();
        SmoothText text = withRightToLeftLanguage(() -> SmoothText.of(font, "אבגד הוזח", settings), 1);
        assertTrue(text.isShortened());
        assertEquals("…" + reverse("אבג"), text.getText());
        assertTrue(text.getWidth() <= settings.getMaxWidth());
        assertFalse(SmoothText.of(font, "אב", settings).isShortened());
    }

    private static SmoothText withRightToLeftLanguage(Supplier<SmoothText> text, int expectedLines) {
        return TestFonts.withRightToLeftLanguage(() -> {
            SmoothText result = text.get();
            // Also calculates the layout
            assertEquals(expectedLines, result.getLineCount());
            return result;
        });
    }

    private static String reverse(String text) {
        return new StringBuilder(text).reverse().toString();
    }

    /**
     * @param widestLine a text that fits into the lines exactly
     */
    private static List<String> wrap(String text, String widestLine) {
        List<Component> lines = SmoothTextRenderer.wrap(font, Component.literal(text), SIZE, width(widestLine) + MARGIN);
        // Drawing the text directly has to give the same result as wrapping it first
        SmoothText smoothText = SmoothText.of(font, text, TextSettings.builder().size(SIZE).maxWidth(width(widestLine) + MARGIN).build());
        for (int i = 0; i < smoothText.getLineCount(); i++) {
            assertEquals(lines.get(i).getString(), smoothText.getText().substring(smoothText.getLineStart(i), smoothText.getLineEnd(i)));
        }
        return lines.stream().map(Component::getString).toList();
    }

    private static float width(String text) {
        return SmoothTextRenderer.getWidth(font, text, SIZE);
    }

}
