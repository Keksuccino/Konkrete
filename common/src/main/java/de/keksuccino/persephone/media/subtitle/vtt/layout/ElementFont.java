package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.FontSelection;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import org.jetbrains.annotations.NotNull;

/**
 * The fonts of an element with their size.
 *
 * @param size What an em is, in pixels.
 */
public record ElementFont(@NotNull FontSelection fonts, double size) {

    /** The shaper lays out text at the size where ascent plus descent are 256 pixels, in 1/64 pixels. */
    private static final double SHAPED_HEIGHT = 256.0 * 64.0;

    /**
     * How much space the font needs above the baseline. Whole pixels, so the lines and their boxes are sharp and have no gaps between them.
     */
    static int getAscent(@NotNull OpenTypeFont font, double size) {
        return (int) Math.rint((font.getWebAscent() * size) / font.getUnitsPerEm());
    }

    static int getDescent(@NotNull OpenTypeFont font, double size) {
        return (int) Math.rint((font.getWebDescent() * size) / font.getUnitsPerEm());
    }

    /**
     * The space between two lines that the font asks for.
     */
    static int getLineGap(@NotNull OpenTypeFont font, double size) {
        return (int) Math.rint((font.getWebLineGap() * size) / font.getUnitsPerEm());
    }

    /**
     * How high a line of text is if no style sheet changes it.
     */
    int getLineHeight() {
        return this.getAscent() + this.getDescent() + getLineGap(this.fonts.getMain().font(), this.size);
    }

    /**
     * From the units of the shaper to pixels. The outlines of {@link de.keksuccino.persephone.media.subtitle.glyph.ShapeCache} have the same units.
     */
    public static double getScale(@NotNull OpenTypeFont font, double size) {
        return (size * font.getLineHeight()) / (font.getUnitsPerEm() * SHAPED_HEIGHT);
    }

    /**
     * The ascent of the main font. The lines through or below the text of the element depend on it, no matter which fonts its characters have.
     */
    public int getAscent() {
        return getAscent(this.fonts.getMain().font(), this.size);
    }

    /**
     * The descent of the main font.
     */
    public int getDescent() {
        return getDescent(this.fonts.getMain().font(), this.size);
    }

}
