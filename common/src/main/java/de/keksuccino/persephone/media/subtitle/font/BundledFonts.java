package de.keksuccino.persephone.media.subtitle.font;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Noto fonts of Persephone, which look the same on every computer. The ones for East Asian languages are large, so they only get loaded for characters that they can have, and stay in the memory only as long as a
 * subtitle track uses them.
 */
final class BundledFonts {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String FOLDER = "/assets/persephone/font/noto_sans/";
    private static final String DEFAULT = "noto_sans";
    private static final String JAPANESE = "noto_sans_jp";
    private static final String KOREAN = "noto_sans_kr";
    private static final String SIMPLIFIED_CHINESE = "noto_sans_sc";
    private static final String TRADITIONAL_CHINESE = "noto_sans_tc";
    private static final String EMOJI = "noto_sans_emoji";
    private static final String DEFAULT_FAMILY = "Noto Sans";
    /** Names of the fonts for East Asian languages, of which there are two versions with the same look. */
    private static final Map<String, String> FAMILIES = Map.of("noto sans jp", JAPANESE, "noto sans cjk jp", JAPANESE, "noto sans kr", KOREAN, "noto sans cjk kr", KOREAN, "noto sans sc", SIMPLIFIED_CHINESE, "noto sans cjk sc", SIMPLIFIED_CHINESE, "noto sans tc", TRADITIONAL_CHINESE, "noto sans cjk tc", TRADITIONAL_CHINESE);
    /** First and last characters of the areas that the fonts for East Asian languages can have, including symbols like stars and notes. */
    private static final int[] EAST_ASIAN_RANGES = {0x1100, 0x11FF, 0x2000, 0x2BFF, 0x2E80, 0x9FFF, 0xA960, 0xA97F, 0xAC00, 0xD7FF, 0xF900, 0xFAFF, 0xFE10, 0xFE6F, 0xFF00, 0xFFEF, 0x1F100, 0x1F2FF, 0x20000, 0x3FFFF};
    /** Korean letters. Nearly all of them are only in the Korean font. */
    private static final int[] HANGUL_RANGES = {0x1100, 0x11FF, 0x3130, 0x318F, 0xA960, 0xA97F, 0xAC00, 0xD7FF, 0xFFA0, 0xFFDC};
    /** Chinese characters. Every one of the fonts has other ones. */
    private static final int[] CHINESE_RANGES = {0x2E80, 0x2FDF, 0x3400, 0x9FFF, 0xF900, 0xFAFF, 0x20000, 0x3FFFF};
    private static final int[] EMOJI_RANGES = {0x2000, 0x2BFF, 0x3030, 0x303D, 0x1F000, 0x1FAFF};

    private static final Map<String, WeakReference<OpenTypeFont>> LOADED_FONTS = new HashMap<>();

    private BundledFonts() {
    }

    /**
     * The font for everything that doesn't say which one it wants.
     */
    @NotNull
    static OpenTypeFont getDefault() {
        return load(DEFAULT);
    }

    /**
     * If a request means the default font. The one of Persephone always comes first then, because looking for others takes much longer.
     */
    static boolean isDefault(@NotNull String family) {
        return family.equalsIgnoreCase(DEFAULT_FAMILY);
    }

    /**
     * Finds a font by the name of its family.
     *
     * @return The default font if no other one has the name.
     */
    @NotNull
    static OpenTypeFont get(@NotNull String family) {
        return load(FAMILIES.getOrDefault(family.toLowerCase(Locale.ROOT), DEFAULT));
    }

    /**
     * Finds a font that has a character.
     *
     * @param language Decides which font for Chinese characters is the first one, because they look different in every country. NULL if it's unknown.
     */
    @Nullable
    static OpenTypeFont find(int codepoint, @Nullable String language) {
        if (getDefault().getGlyph(codepoint) != 0) return getDefault();
        if (isInRanges(codepoint, EAST_ASIAN_RANGES)) {
            for (String file : getEastAsianFonts(codepoint, language)) {
                OpenTypeFont font = load(file);
                if (font.getGlyph(codepoint) != 0) return font;
            }
        }
        return (isInRanges(codepoint, EMOJI_RANGES) && load(EMOJI).getGlyph(codepoint) != 0) ? load(EMOJI) : null;
    }

    private static boolean isInRanges(int codepoint, int @NotNull [] ranges) {
        for (int i = 0; i < ranges.length; i += 2) {
            if (codepoint >= ranges[i] && codepoint <= ranges[i + 1]) return true;
        }
        return false;
    }

    /**
     * The fonts that can have a character, the best one first. Loading all of them for a character that isn't even there would take a tenth of a second, again and again for every new one.
     */
    @NotNull
    private static List<String> getEastAsianFonts(int codepoint, @Nullable String language) {
        if (isInRanges(codepoint, HANGUL_RANGES)) return List.of(KOREAN);
        List<String> fonts = getEastAsianOrder(language);
        // Everything else, like symbols and Japanese letters, is the same in all of the fonts
        return isInRanges(codepoint, CHINESE_RANGES) ? fonts : fonts.subList(0, 1);
    }

    @NotNull
    private static List<String> getEastAsianOrder(@Nullable String language) {
        String tag = (language == null) ? "" : language.toLowerCase(Locale.ROOT).replace('_', '-');
        if (tag.startsWith("ko")) return List.of(KOREAN, JAPANESE, SIMPLIFIED_CHINESE, TRADITIONAL_CHINESE);
        if (tag.equals("yue") || tag.startsWith("cht") || tag.matches("(zh|zho|chi)-.*(hant|tw|hk|mo).*")) return List.of(TRADITIONAL_CHINESE, SIMPLIFIED_CHINESE, JAPANESE, KOREAN);
        if (tag.startsWith("zh") || tag.startsWith("ch")) return List.of(SIMPLIFIED_CHINESE, TRADITIONAL_CHINESE, JAPANESE, KOREAN);
        // Most signs and songs in subtitles without a fitting language come from Japanese videos
        return List.of(JAPANESE, SIMPLIFIED_CHINESE, TRADITIONAL_CHINESE, KOREAN);
    }

    @NotNull
    private static synchronized OpenTypeFont load(@NotNull String file) {
        WeakReference<OpenTypeFont> reference = LOADED_FONTS.get(file);
        OpenTypeFont font = (reference == null) ? null : reference.get();
        if (font == null) {
            font = read(FOLDER + file + ".ttf");
            LOADED_FONTS.put(file, new WeakReference<>(font));
        }
        return font;
    }

    @NotNull
    private static OpenTypeFont read(@NotNull String path) {
        try (InputStream stream = BundledFonts.class.getResourceAsStream(path)) {
            if (stream != null) {
                List<OpenTypeFont> fonts = OpenTypeFont.readAll(FontSource.of(path, stream.readAllBytes()));
                if (!fonts.isEmpty()) return fonts.get(0);
            }
            LOGGER.error("[PERSEPHONE] A font for subtitles is missing: {}", path);
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read a font for subtitles: {}", path, ex);
        }
        return OpenTypeFont.createEmpty(path);
    }

}
