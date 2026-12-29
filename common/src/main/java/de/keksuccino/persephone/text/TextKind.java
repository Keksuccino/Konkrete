package de.keksuccino.persephone.text;

/**
 * How a text gets shown or used later, so editors can offer fitting tools and highlighting. It's only a hint for them and changes nothing about the text.
 */
public enum TextKind {

    /** Text with Markdown, see {@link de.keksuccino.persephone.markdown.MarkdownParser} for its syntax. */
    MARKDOWN,
    /** Text with {@code &} or {@code §} codes, like the label of a button. */
    FORMATTING_CODES,
    /** Text without any formatting. */
    PLAIN,
    CODE

}
