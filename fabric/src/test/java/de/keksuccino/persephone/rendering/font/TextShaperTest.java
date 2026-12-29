package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.Font;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextShaperTest {

    private static final float TOLERANCE = 1.0E-4F;
    private static final FontDescription OTHER_FONT = new FontDescription.Resource(Identifier.withDefaultNamespace("alt"));
    private static final String FAMILY = "👨‍👩‍👧";

    private static SmoothFont font;

    @BeforeAll
    static void loadFont() {
        font = TestFonts.font(TestFonts.BASE, TestFonts.COLOR_EMOJI, TestFonts.MONO_EMOJI);
    }

    @Test
    void lettersMoveCloserTogetherWhereTheFontWantsThat() {
        assertTrue(layout("AV").width < (layout("A").width + layout("V").width - 0.01F));
    }

    @ParameterizedTest
    @ValueSource(strings = {FAMILY, "🇩🇪", "👍🏽", "1️⃣"})
    void emojisAreASingleColoredGlyph(String emoji) {
        GlyphLayout layout = layout(emoji);
        assertEquals(1, layout.glyphCount);
        assertEquals(1, layout.glyphFaces[0]);
        assertEquals(GlyphLayout.COLORED, layout.glyphFlags[0]);
        assertEquals((2550.0F / 2048.0F) * TestFonts.EMOJI_SCALE, layout.width, TOLERANCE);
        int length = (int)emoji.codePoints().count();
        assertEquals(0.0F, layout.carets[0]);
        for (int i = 1; i < length; i++) {
            assertTrue(Float.isNaN(layout.carets[i]), "the text can't get split at " + i);
        }
        assertEquals(layout.width, layout.carets[length]);
    }

    /**
     * Only the colored glyph itself has the size of emojis. Letters still move closer together, and marks stay above and below them.
     */
    @Test
    void coloredGlyphsDontChangeTheTextAroundThem() throws Exception {
        byte[] file = ColorFonts.textWithColoredAsterisk();
        SmoothFont colored = SmoothFont.builder(FontFile.of("colored", () -> new ByteArrayInputStream(file))).emojiScale(0.5F).backgroundLoading(false).build(new TestFonts.Environment());
        for (String text : List.of("AVATo", "x\u0323\u0301y", "AV*AV*x\u0323\u0301")) {
            GlyphLayout expected = layout(text);
            GlyphLayout actual = TestFonts.layout(colored, text);
            assertEquals(expected.glyphCount, actual.glyphCount);
            assertArrayEquals(expected.glyphY, actual.glyphY, TOLERANCE);
            float shift = 0.0F;
            for (int i = 0; i < expected.glyphCount; i++) {
                assertEquals(expected.glyphX[i] - shift, actual.glyphX[i], TOLERANCE, text + ": " + i);
                boolean asterisk = text.charAt(i) == '*';
                assertEquals(asterisk ? GlyphLayout.COLORED : 0, actual.glyphFlags[i]);
                if (asterisk) shift += layout("*").width * 0.5F;
            }
            assertEquals(expected.width - shift, actual.width, TOLERANCE);
        }
    }

    /**
     * Emoji fonts can have characters without a picture for them, or only the first part of an emoji.
     */
    @Test
    void emojisWithoutAPictureComeFromAnotherFile() throws Exception {
        byte[] images = ColorFonts.cbdt(1, 17, 20);
        SmoothFont emojis = SmoothFont.builder(FontFile.of("base", () -> TestFonts.open(TestFonts.BASE)), FontFile.of("mono", () -> TestFonts.open(TestFonts.MONO_EMOJI)))
                .emojis(FontFile.of("images", () -> new ByteArrayInputStream(images))).backgroundLoading(false).build(new TestFonts.Environment());
        GlyphLayout layout = TestFonts.layout(emojis, "❤\uFE0F");
        assertEquals("Noto Emoji Regular", emojis.family().face(layout.glyphFaces[0]).font().getFontName(Locale.ENGLISH));
        byte[] text = ColorFonts.textWithColoredAsterisk();
        SmoothFont fallback = SmoothFont.builder(FontFile.of("colored", () -> new ByteArrayInputStream(text))).fallbackToNotoSans().backgroundLoading(false).build(new TestFonts.Environment());
        layout = TestFonts.layout(fallback, "1️⃣");
        assertEquals(1, layout.glyphCount);
        assertEquals(GlyphLayout.COLORED, layout.glyphFlags[0]);
    }

    @Test
    void textSelectorsTurnOffTheColors() {
        assertEquals(0, layout("❤\uFE0E").glyphFlags[0]);
        assertEquals(GlyphLayout.COLORED, layout("❤\uFE0F").glyphFlags[0]);
    }

    @Test
    void minecraftDrawsWhatNoFileHas() {
        GlyphLayout layout = layout("aกขb");
        assertEquals(2, layout.glyphCount);
        assertEquals(1, layout.minecraftRuns.length);
        GlyphLayout.MinecraftRun run = layout.minecraftRuns[0];
        assertEquals("กข", read(run.text()));
        assertEquals(layout("a").width, run.x(), TOLERANCE);
        assertEquals(layout("a").width + (2 * TestFonts.MINECRAFT_ADVANCE), layout.glyphX[1], TOLERANCE);
    }

    @Test
    void fontsInStylesGetIgnored() {
        GlyphLayout layout = layout(withFont("aกb", OTHER_FONT));
        assertEquals(2, layout.glyphCount);
        assertEquals(layout("aกb").width, layout.width);
        assertEquals(List.of(FontDescription.DEFAULT), readFonts(layout.minecraftRuns[0].text()), "also for characters that Minecraft draws");
    }

    @Test
    void minecraftDrawsSprites() {
        FontDescription sprite = new FontDescription.AtlasSprite(Identifier.withDefaultNamespace("blocks"), Identifier.withDefaultNamespace("block/stone"));
        GlyphLayout layout = layout(Component.literal("a").append(withFont("b", sprite)));
        assertEquals(1, layout.glyphCount);
        assertEquals(List.of(sprite), readFonts(layout.minecraftRuns[0].text()));
    }

    @Test
    void minecraftsFontUsesFontsInStyles() {
        SmoothFont minecraft = new SmoothFont(null, new TestFonts.Environment());
        GlyphLayout layout = minecraft.layouts().get(withFont("ab", OTHER_FONT).getVisualOrderText(), LayoutOptions.MULTILINE);
        assertEquals(List.of(OTHER_FONT, OTHER_FONT), readFonts(layout.minecraftRuns[0].text()));
    }

    @Test
    void stylesCanUseIconFonts() {
        Identifier id = Identifier.fromNamespaceAndPath("persephone", "test_icons");
        SmoothFont icons = TestFonts.font(new TestFonts.Environment(), builder -> builder.styleId(id).centered(true), TestFonts.MATERIAL_ICONS);
        GlyphLayout layout = layout(Component.literal("H").append(withFont("\uE88A", new FontDescription.Resource(id))).append("H"));
        assertEquals(3, layout.glyphCount);
        assertSame(font, layout.fonts[layout.glyphFonts[0]]);
        assertSame(icons, layout.fonts[layout.glyphFonts[1]]);
        assertEquals(0, layout.minecraftRuns.length);
        // The icon has the same vertical center as the letters
        FontFamily family = icons.family();
        assertNotNull(family);
        IconGlyph home = family.findIcon(0xE88A);
        assertNotNull(home);
        float iconCenter = home.minY() + (home.height() / 2.0F) + layout.fontOffsets[layout.glyphFonts[1]];
        assertEquals(-font.getCapHeight(1.0F) / 2.0F, iconCenter, 0.05F);
    }

    @Test
    void lineBreaksStartNewLines() {
        GlyphLayout layout = layout("ab\ncd\n");
        assertArrayEquals(new int[]{0, 3, 6}, layout.lineStarts);
        assertArrayEquals(new int[]{2, 5, 6}, layout.lineEnds);
        assertEquals(1, layout.glyphLines[layout.glyphCount - 1]);
        assertEquals(0.0F, layout.carets[3]);
        assertEquals(layout("cd").width, layout.carets[5], TOLERANCE);
        assertEquals(Math.max(layout("ab").width, layout("cd").width), layout.width, TOLERANCE);

        GlyphLayout singleLine = font.layouts().get("ab\ncd", LayoutOptions.SINGLE_LINE, true);
        assertEquals(1, singleLine.lineCount);
        assertEquals(layout("ab cd").width, singleLine.width, TOLERANCE);
    }

    @Test
    void tabsAreSpaces() {
        assertEquals(layout("a b").width, layout("a\tb").width, TOLERANCE);
    }

    @Test
    void linesBelowTheTextSplitWhereTheirColorChanges() {
        GlyphLayout layout = layout("§nab§9§ncd§rx");
        assertEquals(2, layout.decorations.length);
        assertTrue(layout.decorations[0].underline());
        assertEquals(0.0F, layout.decorations[0].start());
        assertEquals(layout.carets[2], layout.decorations[0].end());
        assertEquals(layout.carets[2], layout.decorations[1].start());
        assertEquals(layout.carets[4], layout.decorations[1].end());
        assertNotEquals(layout.decorations[0].style(), layout.decorations[1].style());
    }

    @Test
    void boldAndItalicTextGetsSynthesized() {
        GlyphLayout layout = layout("a§lb§r§oc§r§l§od");
        assertArrayEquals(new byte[]{0, 1, 2, 3}, layout.glyphVariants);
        assertTrue(layout("§lmmmm").width > layout("mmmm").width);
    }

    /**
     * AWT tilts every glyph on its own, so the engine has to know how much, to put the marks above the tilted letters.
     */
    @Test
    void marksFollowTiltedLetters() throws Exception {
        Font plain = LoadedFace.read(TestFonts.open(TestFonts.BASE)).font().deriveFont(1000.0F);
        double plainTop = plain.createGlyphVector(LoadedFace.RENDER_CONTEXT, "l").getOutline().getBounds2D().getMaxX();
        Rectangle2D tilted = plain.deriveFont(Font.ITALIC).createGlyphVector(LoadedFace.RENDER_CONTEXT, "l").getOutline().getBounds2D();
        assertEquals(LoadedFace.ITALIC_SLANT, (tilted.getMaxX() - plainTop) / -tilted.getMinY(), 1.0E-3D);

        GlyphLayout normal = layout("N\u0304");
        GlyphLayout italic = layout("§oN\u0304");
        assertNotNull(normal.glyphY);
        assertNotNull(italic.glyphY);
        assertTrue(normal.glyphY[1] < -0.05F);
        assertEquals(normal.glyphY[1], italic.glyphY[1], TOLERANCE);
        assertEquals(normal.glyphX[1] - (normal.glyphY[1] * LoadedFace.ITALIC_SLANT), italic.glyphX[1], TOLERANCE);
        assertNull(layout("Normal text").glyphY, "nearly all texts don't need the memory for it");
    }

    @Test
    void variantsWithOwnFilesDontGetSynthesized() {
        TestFonts.Environment environment = new TestFonts.Environment();
        SmoothFont variants = TestFonts.font(environment, builder -> builder.bold(environment.file(TestFonts.JAPANESE)), TestFonts.BASE);
        GlyphLayout layout = TestFonts.layout(variants, "a§la§r§l§oa§r§oa§r§lд");
        assertArrayEquals(new byte[]{0, 1, 1, 0, 1}, layout.glyphFaces);
        // Bold italic text only has to get tilted anymore
        assertArrayEquals(new byte[]{0, 0, 2, 2, 0}, layout.glyphVariants);
    }

    @Test
    void obfuscationDoesntChangeSpaces() {
        assertArrayEquals(new byte[]{GlyphLayout.OBFUSCATED, 0, GlyphLayout.OBFUSCATED}, layout("§ka b").glyphFlags);
        assertTrue(layout("§ka").animated);
        assertFalse(layout("a").animated);
    }

    @Test
    void letterSpacingIsOnlyBetweenCharacters() {
        GlyphLayout normal = layout("ab😀");
        GlyphLayout spaced = font.layouts().get("ab😀", new LayoutOptions(true, 0.5F, 0.0F, 0), true);
        assertEquals(normal.width + 1.0F, spaced.width, TOLERANCE);
        assertEquals(normal.glyphX[1] + 0.5F, spaced.glyphX[1], TOLERANCE);
        assertEquals(normal.carets[2] + 1.0F, spaced.carets[2], TOLERANCE);
        assertEquals(spaced.width, spaced.carets[3], TOLERANCE);
    }

    @Test
    void textWithoutVisibleCharacters() {
        assertEquals(0, layout("").lineCount);
        GlyphLayout onlyCodes = layout("§a§l");
        assertEquals(1, onlyCodes.lineCount);
        assertEquals(0.0F, onlyCodes.width);
        assertEquals(2, layout("§a\n§b").lineCount);
    }

    @Test
    void layoutsGetReused() {
        assertSame(layout("cached"), layout("cached"));
        assertSame(layout("§acached"), layout(Component.literal("§acached")));
        GlyphLayout old = layout("cached");
        FontLifecycle.invalidateLayouts();
        assertNotEquals(old, layout("cached"));
    }

    @Test
    void longTextsDontFillTheMemory() {
        SmoothFont editorFont = TestFonts.font(TestFonts.BASE);
        String longText = "a".repeat(LayoutCache.MAX_CODEPOINTS / 4);
        for (int i = 0; i < 10; i++) {
            TestFonts.layout(editorFont, longText + i);
        }
        assertEquals(3, editorFont.layouts().size());
        // Texts above the limit still have to get reused in the next frame
        String hugeText = "a".repeat(LayoutCache.MAX_CODEPOINTS + 1);
        assertSame(TestFonts.layout(editorFont, hugeText), TestFonts.layout(editorFont, hugeText));
        assertEquals(1, editorFont.layouts().size());
    }

    private static GlyphLayout layout(String text) {
        return TestFonts.layout(font, text);
    }

    private static GlyphLayout layout(Component text) {
        return font.layouts().get(text.getVisualOrderText(), LayoutOptions.MULTILINE);
    }

    private static Component withFont(String text, FontDescription font) {
        return Component.literal(text).withStyle(style -> style.withFont(font));
    }

    private static List<FontDescription> readFonts(FormattedCharSequence text) {
        List<FontDescription> fonts = new ArrayList<>();
        text.accept((index, style, codepoint) -> fonts.add(style.getFont()));
        return fonts;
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
