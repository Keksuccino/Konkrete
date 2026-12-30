package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import de.keksuccino.persephone.rendering.font.NotoSansFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Noto fonts of Persephone, which look the same on every computer. All of them only get loaded for characters that they can have, and stay in the memory only as long as a subtitle track uses them, because
 * the ones for East Asian languages are large.
 */
final class BundledFonts {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String DEFAULT_FAMILY = "Noto Sans";
    private static final Map<String, NotoSansFile> FAMILIES = createFamilies();
    /** First and last characters of the areas that the fonts for East Asian languages can have, including symbols like stars and notes. */
    private static final int[] EAST_ASIAN_RANGES = {0x1100, 0x11FF, 0x2000, 0x2BFF, 0x2E80, 0x9FFF, 0xA960, 0xA97F, 0xAC00, 0xD7FF, 0xF900, 0xFAFF, 0xFE10, 0xFE6F, 0xFF00, 0xFFEF, 0x1F100, 0x1F2FF, 0x20000, 0x3FFFF};
    /** Korean letters. Nearly all of them are only in the Korean font. */
    private static final int[] HANGUL_RANGES = {0x1100, 0x11FF, 0x3130, 0x318F, 0xA960, 0xA97F, 0xAC00, 0xD7FF, 0xFFA0, 0xFFDC};
    /** Chinese characters. Every one of the fonts has other ones. */
    private static final int[] CHINESE_RANGES = {0x2E80, 0x2FDF, 0x3400, 0x9FFF, 0xF900, 0xFAFF, 0x20000, 0x3FFFF};
    private static final int[] EMOJI_RANGES = {0x2000, 0x2BFF, 0x3030, 0x303D, 0x1F000, 0x1FAFF};

    private static final Map<NotoSansFile, WeakReference<OpenTypeFont>> LOADED_FONTS = new EnumMap<>(NotoSansFile.class);

    private BundledFonts() {
    }

    /**
     * The names of all fonts except for the default one. The ones for East Asian languages have two, because there are two versions with the same look.
     */
    @NotNull
    private static Map<String, NotoSansFile> createFamilies() {
        Map<String, NotoSansFile> families = new HashMap<>();
        Map.of("jp", NotoSansFile.JAPANESE, "kr", NotoSansFile.KOREAN, "sc", NotoSansFile.SIMPLIFIED_CHINESE, "tc", NotoSansFile.TRADITIONAL_CHINESE).forEach((name, file) -> {
            families.put("noto sans " + name, file);
            families.put("noto sans cjk " + name, file);
        });
        for (NotoSansFile file : NotoSansFile.values()) {
            if (file.hasOwnScript()) families.put("noto sans " + file.name().toLowerCase(Locale.ROOT).replace('_', ' '), file);
        }
        return families;
    }

    /**
     * The font for everything that doesn't say which one it wants.
     */
    @NotNull
    static OpenTypeFont getDefault() {
        return load(NotoSansFile.MAIN);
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
     * @return NULL if none of them has the name.
     */
    @Nullable
    static OpenTypeFont get(@NotNull String family) {
        NotoSansFile file = isDefault(family) ? NotoSansFile.MAIN : FAMILIES.get(family.toLowerCase(Locale.ROOT));
        return (file == null) ? null : load(file);
    }

    /**
     * Finds a font that has a character.
     *
     * @param language Decides which font for Chinese characters is the first one, because they look different in every country. NULL if it's unknown.
     */
    @Nullable
    static OpenTypeFont find(int codepoint, @Nullable String language) {
        if (getDefault().getGlyph(codepoint) != 0) return getDefault();
        NotoSansFile scriptFile = NotoSansFile.findByScript(codepoint);
        if (scriptFile != null && load(scriptFile).getGlyph(codepoint) != 0) return load(scriptFile);
        if (isInRanges(codepoint, EAST_ASIAN_RANGES)) {
            for (NotoSansFile file : getEastAsianFonts(codepoint, language)) {
                OpenTypeFont font = load(file);
                if (font.getGlyph(codepoint) != 0) return font;
            }
        }
        return (isInRanges(codepoint, EMOJI_RANGES) && load(NotoSansFile.EMOJI).getGlyph(codepoint) != 0) ? load(NotoSansFile.EMOJI) : null;
    }

    private static boolean isInRanges(int codepoint, int @NotNull [] ranges) {
        for (int i = 0; i < ranges.length; i += 2) {
            if (codepoint >= ranges[i] && codepoint <= ranges[i + 1]) return true;
        }
        return false;
    }

    /**
     * The fonts that can have a character, the best one first. Loading all of them for a character that isn't even there would take more than a tenth of a second, again and again for every new one.
     */
    @NotNull
    private static List<NotoSansFile> getEastAsianFonts(int codepoint, @Nullable String language) {
        if (isInRanges(codepoint, HANGUL_RANGES)) return List.of(NotoSansFile.KOREAN);
        List<NotoSansFile> fonts = getEastAsianOrder(language);
        // Everything else, like symbols and Japanese letters, is the same in all of the fonts
        return isInRanges(codepoint, CHINESE_RANGES) ? fonts : fonts.subList(0, 1);
    }

    @NotNull
    private static List<NotoSansFile> getEastAsianOrder(@Nullable String language) {
        String tag = (language == null) ? "" : language.toLowerCase(Locale.ROOT).replace('_', '-');
        if (tag.startsWith("ko")) return List.of(NotoSansFile.KOREAN, NotoSansFile.JAPANESE, NotoSansFile.SIMPLIFIED_CHINESE, NotoSansFile.TRADITIONAL_CHINESE);
        if (tag.equals("yue") || tag.startsWith("cht") || tag.matches("(zh|zho|chi)-.*(hant|tw|hk|mo).*")) return List.of(NotoSansFile.TRADITIONAL_CHINESE, NotoSansFile.SIMPLIFIED_CHINESE, NotoSansFile.JAPANESE, NotoSansFile.KOREAN);
        if (tag.startsWith("zh") || tag.startsWith("ch")) return List.of(NotoSansFile.SIMPLIFIED_CHINESE, NotoSansFile.TRADITIONAL_CHINESE, NotoSansFile.JAPANESE, NotoSansFile.KOREAN);
        // Most signs and songs in subtitles without a fitting language come from Japanese videos
        return List.of(NotoSansFile.JAPANESE, NotoSansFile.SIMPLIFIED_CHINESE, NotoSansFile.TRADITIONAL_CHINESE, NotoSansFile.KOREAN);
    }

    @NotNull
    private static synchronized OpenTypeFont load(@NotNull NotoSansFile file) {
        WeakReference<OpenTypeFont> reference = LOADED_FONTS.get(file);
        OpenTypeFont font = (reference == null) ? null : reference.get();
        if (font == null) {
            font = read("/assets/persephone/" + file.path());
            LOADED_FONTS.put(file, new WeakReference<>(font));
        }
        return font;
    }

    @NotNull
    private static OpenTypeFont read(@NotNull String path) {
        try (InputStream stream = BundledFonts.class.getResourceAsStream(path)) {
            if (stream != null) {
                List<OpenTypeFont> fonts = OpenTypeFont.readAll(FontSource.of(path, Woff2Reader.readFont(stream)));
                if (!fonts.isEmpty()) return fonts.get(0);
            }
            LOGGER.error("[PERSEPHONE] A font for subtitles is missing: {}", path);
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read a font for subtitles: {}", path, ex);
        }
        return OpenTypeFont.createEmpty(path);
    }

}
