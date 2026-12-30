package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * How a part of a text looks (3GPP TS 26.245, section 5.15). A style always has all values, also the ones that are the same as in the default style of the track.
 *
 * @param start The first character with the style, see {@link SampleText} for how they get counted. 0 for the default style.
 * @param end The first character that doesn't have the style anymore. 0 for the default style.
 * @param font Number of the font in the font table.
 * @param face A combination of the flags in this class.
 * @param size Size of the font in units of the track. 0 if the file doesn't tell it.
 * @param color 0xRRGGBBAA. An alpha of 255 is opaque.
 */
record StyleRecord(int start, int end, int font, int face, int size, int color) {

    static final int BOLD = 1;
    static final int ITALIC = 2;
    static final int UNDERLINE = 4;

    static final int SIZE = 12;
    /** Size of a record in the samples of QuickTime text. */
    static final int QUICK_TIME_SIZE = 20;

    @NotNull
    static StyleRecord read(@NotNull ByteBuffer source) {
        return new StyleRecord(source.getShort() & 0xFFFF, source.getShort() & 0xFFFF, source.getShort() & 0xFFFF, source.get() & 0xFF, source.get() & 0xFF, source.getInt());
    }

    /**
     * Reads a record of QuickTime text (a TextEdit style scrap). It only has a start, and ends where the next one starts.
     */
    @NotNull
    static StyleRecord readQuickTime(@NotNull ByteBuffer source) {
        int start = source.getInt();
        // The height and the ascent of the line, which depend on the font
        source.getInt();
        int font = source.getShort() & 0xFFFF;
        int face = source.get() & 0xFF;
        source.get();
        int size = source.getShort() & 0xFFFF;
        return new StyleRecord(start, Integer.MAX_VALUE, font, face, size, readQuickTimeColor(source));
    }

    /**
     * Reads a color with 16 bits for red, green and blue, and without an alpha.
     */
    static int readQuickTimeColor(@NotNull ByteBuffer source) {
        int red = source.getShort() >>> 8;
        int green = source.getShort() >>> 8;
        int blue = source.getShort() >>> 8;
        return ((red & 0xFF) << 24) | ((green & 0xFF) << 16) | ((blue & 0xFF) << 8) | 0xFF;
    }

    @NotNull
    StyleRecord withRange(int start, int end) {
        return new StyleRecord(start, end, this.font, this.face, this.size, this.color);
    }

}
