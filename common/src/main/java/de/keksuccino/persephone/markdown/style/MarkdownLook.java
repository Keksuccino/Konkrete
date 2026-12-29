package de.keksuccino.persephone.markdown.style;

/**
 * A complete look for Markdown texts, with a value for every option of a {@link MarkdownStyle}. Set it with
 * {@link de.keksuccino.persephone.markdown.MarkdownRenderer#applyLook(MarkdownLook)}. That overwrites all options, so change single ones after it.<br><br>
 * The font isn't a part of the look. It always is the one of Minecraft until {@link de.keksuccino.persephone.markdown.MarkdownRenderer#setFont} changes it.
 */
public enum MarkdownLook {

    /** The look Markdown text has by default: white text on gray panels and gray lines. */
    CLASSIC,
    /** Pixel art made for the Minecraft font: warm colors, gold ornaments, dithered lines and markers drawn pixel by pixel. */
    PIXEL,
    /** A plain look in the colors of a {@link MarkdownTheme}. Made for smooth fonts, but doesn't set one, so the renderer also needs a {@link de.keksuccino.persephone.markdown.MarkdownFont#smooth}. */
    NEUTRAL

}
