package de.keksuccino.persephone.rendering.font;

/**
 * The fonts that come with Persephone.
 */
public final class SmoothFonts {

    /**
     * Google's Noto Sans, a font for user interfaces that works for nearly every text. Contains Latin, Greek, Cyrillic, Arabic, Hebrew, Thai, Lao, Armenian, Georgian, Devanagari, Tamil,
     * Kannada, Malayalam, Gothic, Chinese, Japanese and Korean, as well as emojis with colors.
     *
     * <p>Fonts with files of their own can use it for all characters they don't have, see {@link SmoothFont.Builder#fallbackToNotoSans()}.</p>
     */
    public static final SmoothFont NOTO_SANS = SmoothFont.builder(NotoSans.BUNDLED.base()).fallbackToNotoSans().name("noto_sans").build();

    /**
     * Minecraft's own pixelated font, for GUIs that let people choose between both. Only looks sharp if the text size is a multiple of {@link TextSettings#DEFAULT_SIZE}.
     */
    public static final SmoothFont MINECRAFT = new SmoothFont(null, FontEnvironment.CLIENT);

    private SmoothFonts() {
    }

}
