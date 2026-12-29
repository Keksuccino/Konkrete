package de.keksuccino.persephone.text;

/**
 * What a text renders, so editors can show the tools that fit to it.
 */
public enum TextKind {

    MARKDOWN,
    /** Text with {@code &} or {@code §} codes, like the label of a button. */
    FORMATTING_CODES,
    /** Text without any formatting. */
    PLAIN,
    CODE

}
