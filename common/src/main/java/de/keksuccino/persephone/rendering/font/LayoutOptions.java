package de.keksuccino.persephone.rendering.font;

/**
 * Everything besides the text itself that changes how it gets laid out. All sizes are relative to the text size.
 *
 * @param multiline if line breaks start new lines
 * @param letterSpacing gets added between two characters
 * @param maxWidth 0 for no limit
 * @param maxLines 0 for no limit
 */
record LayoutOptions(boolean multiline, float letterSpacing, float maxWidth, int maxLines) {

    static final LayoutOptions MULTILINE = new LayoutOptions(true, 0.0F, 0.0F, 0);
    static final LayoutOptions SINGLE_LINE = new LayoutOptions(false, 0.0F, 0.0F, 0);

}
