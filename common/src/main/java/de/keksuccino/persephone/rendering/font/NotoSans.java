package de.keksuccino.persephone.rendering.font;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The files of Noto Sans, for {@link SmoothFonts#NOTO_SANS} and for all fonts with {@link SmoothFont.Builder#fallbackToNotoSans()}. All of them use the same {@link FontFile} objects, so every file is only in memory once.
 */
final class NotoSans {

    /** Compared to the text size, and nearly the same in all files. */
    private static final float CAP_HEIGHT = 0.714F;
    /** The languages of the game that need a file with an own script. Text waits for it, so it isn't invisible for a moment. */
    private static final Map<String, NotoSansFile> SCRIPT_LANGUAGES = Map.ofEntries(
            Map.entry("ar_sa", NotoSansFile.ARABIC),
            Map.entry("fa_ir", NotoSansFile.ARABIC),
            Map.entry("got_de", NotoSansFile.GOTHIC),
            Map.entry("he_il", NotoSansFile.HEBREW),
            Map.entry("hy_am", NotoSansFile.ARMENIAN),
            Map.entry("ka_ge", NotoSansFile.GEORGIAN),
            Map.entry("kn_in", NotoSansFile.KANNADA),
            Map.entry("lo_la", NotoSansFile.LAO),
            Map.entry("ta_in", NotoSansFile.TAMIL),
            Map.entry("th_th", NotoSansFile.THAI),
            Map.entry("yi_de", NotoSansFile.HEBREW),
            Map.entry("zlm_arab", NotoSansFile.ARABIC));

    /** Has to be behind all other constants, because creating it already needs them. */
    static final NotoSans BUNDLED = new NotoSans(file -> FontFile.of(Identifier.fromNamespaceAndPath("persephone", file.path())));

    private final FontFile base;
    private final FontLayer layer;

    /**
     * @param files opens one of the files
     */
    NotoSans(@NotNull Function<NotoSansFile, FontFile> files) {
        this.base = files.apply(NotoSansFile.MAIN);
        Map<NotoSansFile, FontFile> scripts = new EnumMap<>(NotoSansFile.class);
        for (NotoSansFile file : NotoSansFile.values()) {
            if (file.hasOwnScript()) scripts.put(file, files.apply(file).onlyForCharacters(file::isMadeFor));
        }
        // Emojis without colors, for symbols that aren't meant as emojis. Much smaller than all files after it, which have some of them too.
        FontFile monochromeEmoji = files.apply(NotoSansFile.EMOJI).onlyFor();
        // The scripts keep unknown characters from loading all files, which takes long, and Korean text from loading the Japanese file. Characters with the width of Chinese ones exist for Latin letters too.
        FontFile japanese = files.apply(NotoSansFile.JAPANESE).onlyFor(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile korean = files.apply(NotoSansFile.KOREAN).onlyFor(UnicodeScript.HANGUL, UnicodeScript.HAN, UnicodeScript.LATIN);
        FontFile simplifiedChinese = files.apply(NotoSansFile.SIMPLIFIED_CHINESE).onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile traditionalChinese = files.apply(NotoSansFile.TRADITIONAL_CHINESE).onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile colorEmoji = files.apply(NotoSansFile.COLOR_EMOJI).onlyFor();
        List<FontFile> regular = this.createOrder(null, scripts.values(), monochromeEmoji, japanese, korean, simplifiedChinese, traditionalChinese);
        List<FontFile> traditionalOrder = this.createOrder(traditionalChinese, scripts.values(), simplifiedChinese, japanese, korean);
        // Subtitles have a slightly different order, see BundledFonts
        Map<String, List<FontFile>> languageOrders = new HashMap<>();
        languageOrders.put("ja_jp", this.createOrder(japanese, scripts.values(), simplifiedChinese, traditionalChinese, korean));
        languageOrders.put("ko_kr", this.createOrder(korean, scripts.values(), simplifiedChinese, japanese, traditionalChinese));
        languageOrders.put("zh_cn", this.createOrder(simplifiedChinese, scripts.values(), traditionalChinese, japanese, korean));
        languageOrders.put("zh_tw", traditionalOrder);
        languageOrders.put("zh_hk", traditionalOrder);
        languageOrders.put("lzh", traditionalOrder);
        SCRIPT_LANGUAGES.forEach((language, file) -> languageOrders.put(language, List.of(this.base, scripts.get(file))));
        this.layer = new FontLayer(() -> regular, List.of(colorEmoji), Map.of(), languageOrders, CAP_HEIGHT);
    }

    /**
     * The files for a single script come before the large ones, because punctuation like the Arabic comma belongs to no script, and would load all of them otherwise.
     *
     * @param language the large file that nearly all text in the language needs, or NULL if there is none. Has to be directly behind the main file, because text only waits for the first two files.
     */
    @NotNull
    private List<FontFile> createOrder(@Nullable FontFile language, @NotNull Collection<FontFile> scripts, @NotNull FontFile... others) {
        List<FontFile> files = new ArrayList<>();
        files.add(this.base);
        if (language != null) files.add(language);
        files.addAll(scripts);
        files.addAll(List.of(others));
        return files;
    }

    /**
     * The file for Latin, Greek, Cyrillic and Devanagari. Defines the metrics of {@link SmoothFonts#NOTO_SANS}.
     */
    @NotNull
    FontFile base() {
        return this.base;
    }

    /**
     * All files, including the main one.
     */
    @NotNull
    FontLayer layer() {
        return this.layer;
    }

}
