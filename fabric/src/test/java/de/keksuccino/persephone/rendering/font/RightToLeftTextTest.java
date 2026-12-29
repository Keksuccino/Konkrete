package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.media.subtitle.shape.TinyFont;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.StringJoiner;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.coverage;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.lookup;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Arabic and Hebrew in a font that only has a few letters. All of its glyphs have a name in {@link #GLYPHS}. The letters i, m and f behind a name mean that it's the glyph for the start, the middle or
 * the end of a word.
 */
class RightToLeftTextTest {

    private static final float SIZE = 10.0F;
    private static final float TOLERANCE = 1.0E-3F;
    private static final String CHARACTERS = " ab12().אבג\u05B8\u0628\u06CC\u062F\u0644\u0627\u064E";
    /** Beh, Farsi Yeh and Lam (B, Y, L) are connected with both of their neighbors, Dal and Alef (D, A) only with the one in front of them. LA is Lam and Alef in one glyph. The marks are ' and ^. */
    private static final List<String> GLYPHS = List.of("?", "_", "a", "b", "1", "2", "(", ")", ".", "alef", "bet", "gimel", "'", "B", "Y", "D", "L", "A", "^", "Bi", "Yi", "Li", "Bm", "Ym", "Lm", "Bf", "Yf", "Df", "Lf", "Af", "LA", "LAf");

    private static SmoothFont font;
    /** Has the same letters, but only in its second file. */
    private static SmoothFont secondFile;
    /** Has none of these letters, so Minecraft's font has to draw them. */
    private static SmoothFont notoSans;

    @BeforeAll
    static void createFonts() {
        TinyFont tinyFont = new TinyFont(CHARACTERS, GLYPHS.size() - 1 - CHARACTERS.length()).advance(glyph("'"), 0).advance(glyph("^"), 0);
        // Every form has another width, so wrong ones also change the size of the text
        for (int i = glyph("Bi"); i < GLYPHS.size(); i++) tinyFont.advance(i, 400 + (i * 10));
        byte[] starts = lookup(1, 0, shorts(2, 12, 3, glyph("Bi"), glyph("Yi"), glyph("Li")), coverage(glyph("B"), glyph("Y"), glyph("L")));
        byte[] middles = lookup(1, 0, shorts(2, 12, 3, glyph("Bm"), glyph("Ym"), glyph("Lm")), coverage(glyph("B"), glyph("Y"), glyph("L")));
        byte[] ends = lookup(1, 0, shorts(2, 16, 5, glyph("Bf"), glyph("Yf"), glyph("Df"), glyph("Lf"), glyph("Af")), coverage(glyph("B"), glyph("Y"), glyph("D"), glyph("L"), glyph("A")));
        // The flag lets it ignore marks between the two letters
        byte[] ligatures = lookup(4, 8, shorts(1, 30, 2, 10, 20), shorts(1, 4, glyph("LA"), 2, glyph("Af")), shorts(1, 4, glyph("LAf"), 2, glyph("Af")), coverage(glyph("Li"), glyph("Lm")));
        FontFile tiny = file(tinyFont.layout("GSUB", "arab", new String[]{"init 0", "medi 1", "fina 2", "rlig 3"}, starts, middles, ends, ligatures));
        TestFonts.Environment environment = new TestFonts.Environment();
        font = SmoothFont.builder(tiny).emojis(environment.file(TestFonts.COLOR_EMOJI)).backgroundLoading(false).build(environment);
        secondFile = SmoothFont.builder(environment.file(TestFonts.BASE), tiny).backgroundLoading(false).build(environment);
        notoSans = TestFonts.font(TestFonts.BASE);
    }

    private static FontFile file(TinyFont tinyFont) {
        // AWT doesn't read fonts without a name
        byte[] name = "Tiny".getBytes(StandardCharsets.UTF_16BE);
        byte[] file = tinyFont.table("name", concat(shorts(0, 3, 42, 3, 1, 0x409, 1, name.length, 0, 3, 1, 0x409, 4, name.length, 0, 3, 1, 0x409, 6, name.length, 0), name)).build();
        return FontFile.of("tiny", () -> new ByteArrayInputStream(file));
    }

    /**
     * @param glyphs from the left side of the screen to the right one
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
            "\u0628\u06CC\u0628, Bf Ym Bi",
            "\u062F\u0628\u062F, Df Bi D",
            "\u0628\u200C\u0628, B B",
            "\u0628\u0644\u0627 \u0644\u0627, LA _ LAf Bi",
            "\u0644\u064E\u0627, ^ LA",
            "א\u05B8ב, bet ' alef",
            "אב 12 ג, gimel _ 1 2 _ bet alef",
            "א(ב) ג., . gimel _ ( bet ) alef",
            "a אב (ג) b, a _ ( gimel ) _ bet alef _ b",
            "\u0628\u06281\u0628, B 1 Bf Bi",
            "\u06281\u0628\u0628\u0628, Bf Bm Bi 1 B"
    })
    void everyKindOfTextGetsTheRightLetters(String text, String glyphs) {
        TestFonts.withRightToLeftLanguage(() -> {
            assertEquals(glyphs, glyphs(TestFonts.layout(font, text), 0), "string");
            GlyphLayout layout = font.layouts().get(Component.literal(text), LayoutOptions.MULTILINE);
            assertEquals(glyphs, glyphs(layout, 0), "component");
            // The game already changed the order and replaced some of the letters here
            GlyphLayout visual = font.layouts().get(Component.literal(text).getVisualOrderText(), LayoutOptions.MULTILINE);
            assertEquals(glyphs, glyphs(visual, 0), "visual order");
            assertEquals(layout.width, visual.width, TOLERANCE);
            assertEquals(layout.width * SIZE, SmoothText.of(font, Component.literal(text), TextSettings.DEFAULT).getWidth(), TOLERANCE);
            return null;
        });
    }

    @Test
    void stylesStayAtTheirLetters() {
        Style link = Style.EMPTY.withColor(0xFF0000).withInsertion("link");
        // The game draws the first two letters as a single character, which must not move the style of the ones behind them
        SmoothText text = SmoothText.of(font, Component.literal("\u0644\u0627").append(Component.literal("\u0628").setStyle(link)), TextSettings.DEFAULT);
        assertEquals(link, text.getStyleAt(1.0F, 1.0F));
        assertEquals(Style.EMPTY, text.getStyleAt(text.getWidth() - 1.0F, 1.0F));
        // Another color in the middle of a word doesn't disconnect its letters
        assertEquals("Bf Bm Bi", glyphs(TestFonts.layout(font, "\u0628§c\u0628§r\u0628"), 0));
    }

    @Test
    void caretsAndClicksFindEveryLetter() {
        SmoothText text = SmoothText.of(font, "א\u05B8ב (12) \u0628\u0644\u0627", TextSettings.DEFAULT);
        float previous = -1.0F;
        for (int i = 0; i < text.getText().length(); i++) {
            float caret = text.getCaretX(i);
            float width = text.getCaretX(i + 1) - caret;
            assertTrue(caret >= previous, "caret " + i);
            previous = caret;
            // Marks belong to their letter, and the Lam contains its Alef
            if (width > 0.0F) assertEquals(caret, text.getCaretX(text.getCharacterAt(caret + (width / 2.0F), 1.0F)), TOLERANCE);
        }
        assertEquals(text.getWidth(), text.getCaretX(text.getText().length()), TOLERANCE);
    }

    /**
     * Some fonts give marks a width of their own, and the ones of the last letter are on the left side of the text then.
     */
    @Test
    void marksWithAWidthAreInsideOfTheText() {
        // AWT removes the width of marks. These tables say that both glyphs are letters, and that the font has a place for its marks (which changes nothing here).
        TinyFont tinyFont = new TinyFont("א\u05B8", 0).advance(2, 300).table("GDEF", shorts(1, 0, 12, 0, 0, 0, 2, 1, 1, 2, 1));
        tinyFont.layout("GPOS", "hebr", new String[]{"mark 0"}, lookup(1, 0, shorts(1, 8, 4, 0), coverage(2)));
        SmoothFont wideMarks = SmoothFont.builder(file(tinyFont)).backgroundLoading(false).build(new TestFonts.Environment());
        GlyphLayout layout = TestFonts.layout(wideMarks, "אא\u05B8");
        assertEquals(0.0F, layout.glyphX[0], TOLERANCE);
        assertEquals(1.3F, layout.width, TOLERANCE);
        // The width without the mark would let both letters into one line
        assertEquals(2, wideMarks.layouts().get("אא\u05B8", new LayoutOptions(true, 0.0F, 1.2F, 0), true).lineCount);
    }

    @Test
    void theFirstParagraphIsTheFirstLine() {
        for (String text : List.of("אב\nג", "אב\r\nג")) {
            GlyphLayout layout = TestFonts.layout(font, text);
            assertEquals(2, layout.lineCount);
            assertTrue(glyphs(layout, 0).endsWith("bet alef"));
            assertEquals("gimel", glyphs(layout, 1));
        }
        assertEquals("gimel _ bet alef", glyphs(font.layouts().get("אב\nג", LayoutOptions.SINGLE_LINE, true), 0));
    }

    @Test
    void linesKeepTheDirectionOfTheirParagraph() {
        // Without the first line, the second one would go from left to right
        SmoothText text = SmoothText.of(font, "אב ab.", TextSettings.builder().maxWidth(16.0F).build());
        assertEquals("בא\n.ab", text.getText());
        // Text that only gets drawn has the same lines
        assertEquals(text.getWidth(), SmoothTextRenderer.getWidth(font, "אב ab.", text.getSettings()), TOLERANCE);
    }

    @Test
    void lettersStayConnectedWhereAWordHasToBreak() {
        String word = "\u0628".repeat(6);
        LayoutOptions options = new LayoutOptions(true, 0.0F, 1.95F, 0);
        GlyphLayout layout = font.layouts().get(word, options, true);
        assertEquals(2, layout.lineCount);
        assertEquals("Bm Bm Bi", glyphs(layout, 0));
        assertEquals("Bf Bm Bm", glyphs(layout, 1));
        assertTrue(layout.width <= options.maxWidth());
        GlyphLayout shortened = font.layouts().get(word, new LayoutOptions(true, 0.0F, 1.95F, 1), true);
        assertEquals("Bm Bi", glyphs(shortened, 0));
        assertEquals("…", read(shortened.minecraftRuns[0].text()));
        assertTrue(shortened.width <= options.maxWidth());
        // These two letters aren't connected
        assertEquals("D", glyphs(font.layouts().get("\u062F\u062F", new LayoutOptions(true, 0.0F, 0.6F, 0), true), 1));
    }

    /**
     * Every style and every file gets shaped on its own, but people still see a single word.
     */
    @Test
    void lettersStayConnectedAcrossStylesAndFiles() {
        assertEquals("Bf Bm ^ Bi", glyphs(TestFonts.layout(font, "\u0628\u064E§l\u0628§r\u0628"), 0));
        assertEquals("Df Bi D", glyphs(TestFonts.layout(font, "\u062F§o\u0628\u062F"), 0));
        // AWT says that every file has the invisible character that keeps letters connected, so it comes from the first one
        assertEquals("Bi", glyphs(TestFonts.layout(secondFile, "\u0628\u200D"), 0));
        String word = "\u0628".repeat(6);
        LayoutOptions options = new LayoutOptions(true, 0.0F, TestFonts.layout(secondFile, word).width * 0.6F, 0);
        GlyphLayout broken = secondFile.layouts().get(word, options, true);
        assertEquals("Bm Bm Bi", glyphs(broken, 0));
        assertEquals("Bf Bm Bm", glyphs(broken, 1));
        assertTrue(broken.width <= options.maxWidth());
    }

    /**
     * It can't connect letters on its own, so it needs the special characters of the game for that.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\u0628\u06CC\u0628", "\u0628\u0644\u0627 \u0644\u0627", "\u0628\u0651\u0628", "אב (12) ג", "\u0628a\u0628"})
    void minecraftsFontGetsTheSameAsInTheGame(String text) {
        for (SmoothFont current : List.of(notoSans, new SmoothFont(null, new TestFonts.Environment()))) {
            String expected = read(FormattedBidiReorder.reorder(Component.literal(text), false));
            GlyphLayout layout = TestFonts.layout(current, text);
            // The other characters come from the smooth font
            StringBuilder drawn = new StringBuilder();
            for (GlyphLayout.MinecraftRun run : layout.minecraftRuns) drawn.append(read(run.text()));
            assertEquals((current == notoSans) ? expected.replaceAll("[ a()0-9]", "") : expected, drawn.toString());
            if (current != notoSans) assertEquals(expected.length() * TestFonts.MINECRAFT_ADVANCE, layout.width, TOLERANCE);
        }
    }

    @Test
    void emojisStayComplete() {
        GlyphLayout layout = TestFonts.layout(font, "א👍🏽 ❤️ב");
        assertEquals("bet * _ * alef", glyphs(layout, 0));
    }

    @Test
    void textFieldsKeepTheOrderPeopleTypeIn() {
        TextSettings settings = TextSettings.builder().formattingCodes(false).build();
        SmoothText text = SmoothText.of(font, "אבג", settings);
        assertEquals("אבג", text.getText());
        assertTrue(text.getCaretX(0) < text.getCaretX(1));
        // The font remembers both, and must never mix them up
        for (int i = 0; i < 2; i++) {
            assertEquals("alef bet gimel", glyphs(font.layouts().get("אבג", LayoutOptions.MULTILINE, false), 0));
            assertEquals("gimel bet alef", glyphs(font.layouts().get("אבג", LayoutOptions.MULTILINE, true), 0));
        }
        assertFalse(TestFonts.content("abc").hasRightToLeft());
    }

    private static int glyph(String name) {
        return GLYPHS.indexOf(name);
    }

    private static String glyphs(GlyphLayout layout, int line) {
        StringJoiner names = new StringJoiner(" ");
        for (int i = 0; i < layout.glyphCount; i++) {
            if (layout.glyphLines[i] == line) names.add(((layout.glyphFlags[i] & GlyphLayout.COLORED) != 0) ? "*" : GLYPHS.get(layout.glyphs[i]));
        }
        return names.toString();
    }

    private static String read(FormattedCharSequence text) {
        StringBuilder result = new StringBuilder();
        text.accept((index, style, codepoint) -> {
            result.appendCodePoint(codepoint);
            return true;
        });
        return result.toString();
    }

}
