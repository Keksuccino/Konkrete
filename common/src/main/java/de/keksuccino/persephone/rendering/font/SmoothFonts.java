package de.keksuccino.persephone.rendering.font;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.lang.Character.UnicodeScript;

/**
 * The fonts that come with Persephone.
 */
public final class SmoothFonts {

    private static final FontFile NOTO_SANS_BASE = notoSans("noto_sans");
    /** Emojis without colors, for symbols that aren't meant as emojis. Much smaller than all files after it, which have some of them too. */
    private static final FontFile NOTO_SANS_EMOJI = notoSans("noto_sans_emoji").onlyFor();
    // The scripts keep unknown characters from loading all files, which are 30 MB, and Korean text from loading the Japanese file. Characters with the width of Chinese ones exist for Latin letters too.
    private static final FontFile NOTO_SANS_JP = notoSans("noto_sans_jp").onlyFor(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
    private static final FontFile NOTO_SANS_KR = notoSans("noto_sans_kr").onlyFor(UnicodeScript.HANGUL, UnicodeScript.HAN, UnicodeScript.LATIN);
    private static final FontFile NOTO_SANS_SC = notoSans("noto_sans_sc").onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
    private static final FontFile NOTO_SANS_TC = notoSans("noto_sans_tc").onlyFor(UnicodeScript.HAN, UnicodeScript.BOPOMOFO, UnicodeScript.LATIN);
    private static final FontFile NOTO_COLOR_EMOJI = notoSans("noto_color_emoji").onlyFor();

    /**
     * Google's Noto Sans, a font for user interfaces. Contains Latin, Greek, Cyrillic, Devanagari, Chinese, Japanese and Korean, as well as emojis with colors.
     *
     * <p>Its lines are only as high as its upper case letters, which is good for centering single lines in widgets. Text with multiple lines looks best with a {@linkplain TextSettings.Builder#lineSpacing(float) line spacing}
     * of about a third of the text size.</p>
     */
    public static final SmoothFont NOTO_SANS = SmoothFont.builder(NOTO_SANS_BASE, NOTO_SANS_EMOJI, NOTO_SANS_JP, NOTO_SANS_KR, NOTO_SANS_SC, NOTO_SANS_TC)
            .name("noto_sans")
            .emojis(NOTO_COLOR_EMOJI)
            // Emojis are bigger than letters, so they wouldn't fit into the small lines
            .emojiScale(0.86F)
            .language("ja_jp", NOTO_SANS_BASE, NOTO_SANS_JP, NOTO_SANS_SC, NOTO_SANS_TC, NOTO_SANS_KR)
            .language("ko_kr", NOTO_SANS_BASE, NOTO_SANS_KR, NOTO_SANS_SC, NOTO_SANS_JP, NOTO_SANS_TC)
            .language("zh_cn", NOTO_SANS_BASE, NOTO_SANS_SC, NOTO_SANS_TC, NOTO_SANS_JP, NOTO_SANS_KR)
            .language("zh_tw", NOTO_SANS_BASE, NOTO_SANS_TC, NOTO_SANS_SC, NOTO_SANS_JP, NOTO_SANS_KR)
            .language("zh_hk", NOTO_SANS_BASE, NOTO_SANS_TC, NOTO_SANS_SC, NOTO_SANS_JP, NOTO_SANS_KR)
            .language("lzh", NOTO_SANS_BASE, NOTO_SANS_TC, NOTO_SANS_SC, NOTO_SANS_JP, NOTO_SANS_KR)
            // The font has a lot of empty space above and below its letters
            .yOffset(-10.0F)
            .lineHeightOffset(-20.0F)
            .build();

    /**
     * Minecraft's own pixelated font, for GUIs that let people choose between both. Only looks sharp if the text size is a multiple of {@link TextSettings#DEFAULT_SIZE}.
     */
    public static final SmoothFont MINECRAFT = new SmoothFont(null, FontEnvironment.CLIENT);

    private SmoothFonts() {
    }

    @NotNull
    private static FontFile notoSans(@NotNull String name) {
        return FontFile.of(Identifier.fromNamespaceAndPath("persephone", "font/noto_sans/" + name + ".ttf"));
    }

}
