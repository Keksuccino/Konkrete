package de.keksuccino.persephone.markdown.style;

/**
 * What a headline gets decorated with.
 */
public enum MarkdownHeadlineDecoration {

    NONE,
    /**
     * A line below every line of the headline, from one edge of the text area to the other. So a long headline that wraps into three lines has three of them.
     * They stand in the {@linkplain MarkdownStyle.Headline#linePadding padding} below the lines.
     */
    UNDERLINE,
    /**
     * One line below the whole headline, from one edge of the text area to the other, no matter how many lines the headline wraps into.
     * It takes its own space below the headline, and can fade out to the right, see {@link MarkdownStyle#headlineRuleFadeLength}.
     */
    RULE,
    /** A row of dots that leads from the end of the headline to the right edge of the text area. Only left-aligned headlines have it. */
    LEADER

}
