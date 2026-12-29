package de.keksuccino.persephone.markdown;

/**
 * Where the letters of a {@link MarkdownFont} sit inside a line, in pixels of text at its normal size. Everything that has to fit to the letters gets its place from this, like list markers and underlines.
 *
 * @param baseline the distance from the top of a line to the baseline its letters stand on
 * @param capHeight the height of upper case letters. There can be more space above them, for example for accents.
 * @param xHeight the height of lower case letters like "x"
 * @param underlineOffset the distance from the baseline down to the top of an underline
 * @param underlineThickness how thick underlines and the lines through text are
 * @param glyphSpacing the width of the empty space the font puts behind the last letter of a text
 * @param pixelFont if the font is made of pixels, which only stay sharp at whole positions
 */
public record MarkdownFontMetrics(float baseline, float capHeight, float xHeight, float underlineOffset, float underlineThickness, float glyphSpacing, boolean pixelFont) {

    /**
     * Minecraft's font draws its letters on a grid of 9 rows: capital letters fill the upper 7 rows, the 8th row holds descenders, and underlines fill the 9th one. Lower case letters like "x" are 5 rows
     * tall, and every letter is followed by one empty column. Fonts of resource packs use the same grid, and there is no way to ask them for these numbers.
     */
    public static final MarkdownFontMetrics MINECRAFT = new MarkdownFontMetrics(7.0F, 7.0F, 5.0F, 1.0F, 1.0F, 1.0F, true);

}
