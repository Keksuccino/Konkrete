package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The main file of most fonts here are the icons, because nearly all characters are missing in it.
 */
class NotoSansFallbackTest {

    private static final float SIZE = 10.0F;
    private static final String JAPANESE = "Noto Sans JP Regular";
    private static final String KOREAN = "Noto Sans KR Regular";
    private static final String CHINESE = "Noto Sans SC Regular";
    private static final String EMOJI = "Noto Emoji Regular";

    /** Shares the loaded files between all tests, because the big ones take long. Tests that count how often a file gets loaded need an environment of their own. */
    private static final TestFonts.Environment SHARED = new TestFonts.Environment();

    private final TestFonts.Environment environment = new TestFonts.Environment();
    private final FontFile icons = this.environment.file(TestFonts.MATERIAL_ICONS);

    private SmoothFont font(UnaryOperator<SmoothFont.Builder> settings, FontFile... fallbacks) {
        // Before everything else, because the order of the calls must not change anything
        return settings.apply(SmoothFont.builder(this.icons, fallbacks).fallbackToNotoSans().backgroundLoading(false)).build(this.environment);
    }

    /**
     * Returns the name that the file has inside of itself.
     */
    private static String fileOf(SmoothFont font, String text) {
        GlyphLayout layout = TestFonts.layout(font, text);
        FontFamily family = font.family();
        assertNotNull(family);
        assertTrue(layout.glyphCount > 0, "Minecraft draws it");
        LoadedFace face = family.face(layout.glyphFaces[0]);
        assertNotNull(face);
        return face.font().getFontName(Locale.ENGLISH);
    }

    @ParameterizedTest
    @CsvSource({
            "en_us, \uE88A, Material Symbols Rounded SemiBold",
            "en_us, Ж, Noto Sans Regular",
            "en_us, अ, Noto Sans Regular",
            "en_us, 直, Noto Sans JP Regular",
            "en_us, 한, Noto Sans KR Regular",
            "ja_jp, 直, Noto Sans JP Regular",
            "ko_kr, 直, Noto Sans KR Regular",
            "zh_cn, 直, Noto Sans SC Regular",
            "zh_tw, 直, Noto Sans TC Regular",
            "en_us, ع, Noto Sans Arabic Regular",
            "ar_sa, ع, Noto Sans Arabic Regular",
            "en_us, ש, Noto Sans Hebrew Regular",
            "en_us, ก, Noto Sans Thai Regular",
            "en_us, ລ, Noto Sans Lao Regular",
            "en_us, Հ, Noto Sans Armenian Regular",
            "en_us, ქ, Noto Sans Georgian Regular",
            "en_us, த, Noto Sans Tamil Regular",
            "en_us, ಕ, Noto Sans Kannada Regular",
            "en_us, മ, Noto Sans Malayalam Regular",
            "en_us, 𐌰, Noto Sans Gothic Regular",
            // Belongs to no script
            "ja_jp, \u060C, Noto Sans Arabic Regular",
            // Marks without a letter, and letters with a joiner between them and their mark
            "en_us, ' \u0CCA', Noto Sans Kannada Regular",
            "en_us, \u25CC\u0D4D, Noto Sans Malayalam Regular",
            "en_us, \u0CB0\u200D\u0CCD\u0CAF, Noto Sans Kannada Regular",
            "en_us, 😀, Noto Color Emoji",
            "en_us, 🇩🇪, Noto Color Emoji",
            "en_us, 1️⃣, Noto Color Emoji",
            "en_us, ❤️, Noto Color Emoji",
            "en_us, ❤, Noto Emoji Regular"
    })
    void everyMissingCharacterComesFromTheRightFile(String language, String text, String file) {
        SHARED.language = language;
        assertEquals(file, fileOf(SmoothFont.builder(this.icons).fallbackToNotoSans().backgroundLoading(false).build(SHARED), text));
        assertEquals(file, fileOf(SmoothFont.builder(() -> List.of(this.icons)).backgroundLoading(false).fallbackToNotoSans().build(SHARED), text), "same for files that are only known when the font loads");
    }

    @Test
    void ownFilesAlwaysWin() {
        this.environment.language = "zh_cn";
        FontFile japanese = this.environment.file(TestFonts.JAPANESE);
        FontFile korean = this.environment.file(TestFonts.KOREAN);
        FontFile emoji = this.environment.file(TestFonts.MONO_EMOJI);
        // Noto Sans would use the Chinese file for all of these
        assertEquals(JAPANESE, fileOf(this.font(builder -> builder, japanese, korean), "直"));
        assertEquals(KOREAN, fileOf(this.font(builder -> builder.language("zh_cn", korean), japanese, korean), "直"));
        SmoothFont withBold = this.font(builder -> builder.bold(japanese));
        assertEquals(JAPANESE, fileOf(withBold, "§l直"));
        assertEquals(CHINESE, fileOf(withBold, "直"));
        assertEquals(KOREAN, fileOf(withBold, "§l한"));
        SmoothFont withEmojis = this.font(builder -> builder.emojis(emoji));
        assertEquals(EMOJI, fileOf(withEmojis, "😀"));
        assertEquals(EMOJI, fileOf(withEmojis, "👍🏽"));
    }

    /**
     * Normal files can have the first character of an emoji, but no picture for all of it.
     */
    @Test
    void normalFilesOnlyDrawEmojisWithASingleCharacter() {
        SmoothFont font = this.font(builder -> builder, this.environment.file(TestFonts.MONO_EMOJI));
        assertEquals(EMOJI, fileOf(font, "😀"));
        for (String emoji : List.of("❤️", "1️⃣", "👍🏽", "🇩🇪")) assertEquals("Noto Color Emoji", fileOf(font, emoji), emoji);
    }

    @Test
    void charactersOnlyLoadTheFilesTheyNeed() {
        SmoothFont font = this.font(builder -> builder);
        TestFonts.layout(font, "\uE88A");
        assertEquals(List.of(TestFonts.MATERIAL_ICONS), List.copyOf(this.environment.loads.keySet()));
        // Telugu is one of the few languages that Noto Sans doesn't have
        assertEquals(1, TestFonts.layout(font, "క").minecraftRuns.length);
        assertEquals(2, this.environment.loads.size());
        assertEquals(1, this.environment.loadsOf(TestFonts.BASE));
        TestFonts.layout(font, "ภาษาไทย");
        assertEquals(3, this.environment.loads.size());
        assertEquals(1, this.environment.loadsOf("noto_sans/noto_sans_thai.woff2"));
    }

    @ParameterizedTest
    @CsvSource({"ko_kr, 한국어, Noto Sans KR Regular", "ar_sa, العربية, Noto Sans Arabic Regular", "zlm_arab, ملايو, Noto Sans Arabic Regular", "th_th, ภาษาไทย, Noto Sans Thai Regular"})
    void textNeverDisappearsWhileTheFileOfTheLanguageLoads(String language, String text, String file) {
        this.environment.language = language;
        SmoothFont font = SmoothFont.builder(this.icons).fallbackToNotoSans().build(this.environment);
        assertEquals(file, fileOf(font, text));
    }

    /**
     * A single character must not load all large files for East Asian languages, only the one that text in the language needs anyway.
     */
    @ParameterizedTest
    @CsvSource({"en_us, noto_sans", "ja_jp, noto_sans_jp", "ko_kr, noto_sans_kr", "zh_cn, noto_sans_sc", "zh_tw, noto_sans_tc"})
    void punctuationOnlyLoadsTheFileOfItsScript(String language, String file) {
        this.environment.language = language;
        TestFonts.layout(this.font(builder -> builder), "\u060C\u061F");
        Set<String> expected = new HashSet<>(List.of(TestFonts.MATERIAL_ICONS, TestFonts.BASE, "noto_sans/noto_sans_arabic.woff2", "noto_sans/" + file + ".woff2"));
        assertEquals(expected, this.environment.loads.keySet());
    }

    /**
     * Everything has to come from one file, or the letters can't get connected.
     */
    @Test
    void joinersNeverSplitWords() {
        for (String word : List.of("\u0CB0\u200D\u0CCD\u0CAF\u0CBE\u0C82\u0C95\u0CCD", "\u0D05\u0D35\u0D28\u0D4D\u200D", "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645")) {
            GlyphLayout layout = TestFonts.layout(this.font(builder -> builder), word);
            for (int i = 0; i < layout.glyphCount; i++) {
                assertEquals(layout.glyphFaces[0], layout.glyphFaces[i], word);
                assertNotEquals(0, layout.glyphs[i], word);
            }
        }
    }

    @Test
    void theMainFileDefinesTheMetrics() {
        SmoothFont normal = TestFonts.font(this.environment, builder -> builder, TestFonts.MATERIAL_ICONS);
        SmoothFont font = this.font(builder -> builder);
        assertEquals(normal.metrics(), font.metrics());
        SmoothFont broken = SmoothFont.builder(this.environment.file("missing.ttf")).fallbackToNotoSans().build(this.environment);
        assertTrue(broken.isMinecraftFont());
        assertTrue(SmoothFont.builder(List::of).fallbackToNotoSans().build(this.environment).isMinecraftFont());
    }

    /**
     * Letters with another size would stand out, for example in fonts that are made of pixels.
     */
    @Test
    void lettersAreAsBigAsTheOnesOfTheMainFile() {
        FontFile main = this.environment.file(TestFonts.KOREAN);
        SmoothFont font = SmoothFont.builder(main).fallbackToNotoSans().backgroundLoading(false).build(this.environment);
        SmoothFont noto = TestFonts.font(TestFonts.BASE);
        float scale = font.getCapHeight(1.0F) / noto.getCapHeight(1.0F);
        assertTrue(Math.abs(scale - 1.0F) > 0.02F, "both have the same size, so this needs another main file: " + scale);
        assertEquals(SmoothTextRenderer.getWidth(noto, "अआ", SIZE) * scale, SmoothTextRenderer.getWidth(font, "अआ", SIZE), 0.01F);
        assertEquals(TestFonts.layout(font, "अ").width, TestFonts.layout(font, "§kअ").width);
        // Colored emojis have a setting of their own
        assertEquals(SmoothTextRenderer.getWidth(this.font(builder -> builder), "🇩🇪", SIZE), SmoothTextRenderer.getWidth(font, "🇩🇪", SIZE), 0.01F);
    }

    @Test
    void fontsShareTheirFilesUntilNobodyNeedsThem() {
        SmoothFont first = this.font(builder -> builder);
        SmoothFont second = this.font(builder -> builder);
        float width = SmoothTextRenderer.getWidth(first, "Ж直", SIZE);
        assertEquals(width, SmoothTextRenderer.getWidth(second, "Ж直", SIZE));
        assertEquals(1, this.environment.loadsOf(TestFonts.BASE));
        assertEquals(1, this.environment.loadsOf(TestFonts.JAPANESE));
        first.unload();
        first.unload();
        FontLifecycle.invalidateLayouts();
        assertEquals(width, SmoothTextRenderer.getWidth(second, "Ж直", SIZE));
        assertEquals(1, this.environment.loadsOf(TestFonts.JAPANESE), "the second font still uses it");
        second.unload();
        assertEquals(width, SmoothTextRenderer.getWidth(second, "Ж直", SIZE));
        assertEquals(2, this.environment.loadsOf(TestFonts.JAPANESE), "the file could be another one after a resource reload");
        assertFalse(second.isMinecraftFont());
    }

}
