package de.keksuccino.persephone.rendering.font;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The files of Noto Sans, for {@link SmoothFonts#NOTO_SANS} and for all fonts with {@link SmoothFont.Builder#fallbackToNotoSans()}. All of them use the same {@link FontFile} objects, so every file is only in memory once.
 */
final class NotoSans {

    static final NotoSans BUNDLED = new NotoSans(name -> FontFile.of(Identifier.fromNamespaceAndPath("persephone", "font/noto_sans/" + name + ".ttf")));

    /** Compared to the text size, and nearly the same in all files. */
    private static final float CAP_HEIGHT = 0.714F;

    private final FontFile base;
    private final FontLayer layer;

    /**
     * @param files returns the file for a name without its folder and extension
     */
    NotoSans(@NotNull Function<String, FontFile> files) {
        this.base = files.apply("noto_sans");
        // Emojis without colors, for symbols that aren't meant as emojis. Much smaller than all files after it, which have some of them too.
        FontFile monochromeEmoji = files.apply("noto_sans_emoji").onlyFor();
        // The scripts keep unknown characters from loading all files, which are 30 MB, and Korean text from loading the Japanese file. Characters with the width of Chinese ones exist for Latin letters too.
        FontFile japanese = files.apply("noto_sans_jp").onlyFor(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile korean = files.apply("noto_sans_kr").onlyFor(UnicodeScript.HANGUL, UnicodeScript.HAN, UnicodeScript.LATIN);
        FontFile simplifiedChinese = files.apply("noto_sans_sc").onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile traditionalChinese = files.apply("noto_sans_tc").onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
        FontFile colorEmoji = files.apply("noto_color_emoji").onlyFor();
        List<FontFile> regular = List.of(this.base, monochromeEmoji, japanese, korean, simplifiedChinese, traditionalChinese);
        List<FontFile> traditionalOrder = List.of(this.base, traditionalChinese, simplifiedChinese, japanese, korean);
        this.layer = new FontLayer(() -> regular, List.of(colorEmoji), Map.of(), Map.of(
                "ja_jp", List.of(this.base, japanese, simplifiedChinese, traditionalChinese, korean),
                "ko_kr", List.of(this.base, korean, simplifiedChinese, japanese, traditionalChinese),
                "zh_cn", List.of(this.base, simplifiedChinese, traditionalChinese, japanese, korean),
                "zh_tw", traditionalOrder,
                "zh_hk", traditionalOrder,
                "lzh", traditionalOrder), CAP_HEIGHT);
    }

    /**
     * The file for everything besides Chinese, Japanese, Korean and emojis. Defines the metrics of {@link SmoothFonts#NOTO_SANS}.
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
