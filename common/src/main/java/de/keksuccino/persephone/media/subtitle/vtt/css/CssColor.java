package de.keksuccino.persephone.media.subtitle.vtt.css;

/**
 * A color of a style sheet.
 *
 * @param argb 0xAARRGGBB, where an alpha of 0 is invisible. Not premultiplied.
 * @param current If it's always the color of the text. Then the number doesn't matter.
 */
public record CssColor(int argb, boolean current) {

    public static final CssColor CURRENT = new CssColor(0, true);
    public static final CssColor TRANSPARENT = new CssColor(0, false);

    public static CssColor of(int argb) {
        return new CssColor(argb, false);
    }

    /**
     * @param textColor The color of the text of the same element.
     * @return 0xAARRGGBB.
     */
    public int resolve(int textColor) {
        return this.current ? textColor : this.argb;
    }

}
