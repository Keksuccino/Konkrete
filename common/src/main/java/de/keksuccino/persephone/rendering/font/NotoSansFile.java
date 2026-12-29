package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files of Noto Sans that come with Persephone. Smooth text and subtitles both use them, so this class has to work without Minecraft.
 *
 * <p>To add a file for another script, it's enough to add it here together with its characters, and its language to {@link NotoSans}. The constant needs the same name as the font, because subtitles can ask for it.</p>
 */
@ApiStatus.Internal
public enum NotoSansFile {

    /** Latin, Greek, Cyrillic, Devanagari and most of the punctuation. */
    MAIN("noto_sans"),
    JAPANESE("noto_sans_jp"),
    KOREAN("noto_sans_kr"),
    SIMPLIFIED_CHINESE("noto_sans_sc"),
    TRADITIONAL_CHINESE("noto_sans_tc"),
    /** Emojis and symbols without colors. */
    EMOJI("noto_sans_emoji"),
    /**
     * Emojis with colors. The outlines of its glyphs are only the single shapes of the pictures, which {@link de.keksuccino.persephone.rendering.font.color.ColorPaintReader} and
     * {@link de.keksuccino.persephone.rendering.font.color.ColorPainter} put together. Code that only draws outlines, like the subtitles, has to use {@link #EMOJI} instead.
     */
    COLOR_EMOJI("noto_color_emoji"),
    ARABIC("noto_sans_arabic", 0x0600, 0x06FF, 0x0750, 0x077F, 0x0870, 0x08FF, 0xFB50, 0xFDFF, 0xFE70, 0xFEFC, 0x10EFD, 0x10EFF),
    ARMENIAN("noto_sans_armenian", 0x0530, 0x058F, 0xFB13, 0xFB17),
    GEORGIAN("noto_sans_georgian", 0x10A0, 0x10FF, 0x1C90, 0x1CBF, 0x2D00, 0x2D2F),
    GOTHIC("noto_sans_gothic", 0x10330, 0x1034F),
    HEBREW("noto_sans_hebrew", 0x0590, 0x05FF, 0xFB1D, 0xFB4F),
    KANNADA("noto_sans_kannada", 0x0C80, 0x0CFF),
    LAO("noto_sans_lao", 0x0E80, 0x0EFF),
    MALAYALAM("noto_sans_malayalam", 0x0D00, 0x0D7F),
    TAMIL("noto_sans_tamil", 0x0B80, 0x0BFF),
    THAI("noto_sans_thai", 0x0E00, 0x0E7F);

    private static final NotoSansFile[] VALUES = values();

    private final String path;
    /** First and last characters of all areas. */
    private final int[] characters;

    NotoSansFile(@NotNull String name, @NotNull int... characters) {
        this.path = "font/noto_sans/" + name + ".woff2";
        this.characters = characters;
    }

    /**
     * Where the file is in the assets of Persephone.
     */
    @NotNull
    public String path() {
        return this.path;
    }

    /**
     * If the file is only made for a single script, so nothing else ever needs it. That's false for the main file, the emojis, and the large files for East Asian languages, which share many characters.
     */
    public boolean hasOwnScript() {
        return this.characters.length > 0;
    }

    /**
     * If a character belongs to the {@linkplain #hasOwnScript() own script} of the file. It doesn't have all of them, because some are too rare.
     */
    public boolean isMadeFor(int codepoint) {
        for (int i = 0; i < this.characters.length; i += 2) {
            if ((codepoint >= this.characters[i]) && (codepoint <= this.characters[i + 1])) return true;
        }
        return false;
    }

    /**
     * Returns the file that is only made for the script of a character, or NULL if there is none.
     */
    @Nullable
    public static NotoSansFile findByScript(int codepoint) {
        // The main file has nearly everything below
        if (codepoint < 0x0530) return null;
        for (NotoSansFile file : VALUES) {
            if (file.isMadeFor(codepoint)) return file;
        }
        return null;
    }

}
