package de.keksuccino.persephone.markdown.style;

/**
 * Where the bar next to a quote stands. It's on the side the quote is aligned to, so on the right for right-aligned quotes. Centered quotes have no bar.
 */
public enum MarkdownQuoteBarPosition {

    /** At the edge of the text area, in the space the quote indent keeps free in front of the text. */
    INSIDE,
    /**
     * In the padding of the renderer, right next to the text area. Containers like scroll areas clip the outer 2 pixels of what they show,
     * so the bar only is completely visible in there if {@link MarkdownStyle#padding} is at least 2 pixels bigger than {@link MarkdownStyle#quoteBarWidth}.
     */
    BORDER

}
