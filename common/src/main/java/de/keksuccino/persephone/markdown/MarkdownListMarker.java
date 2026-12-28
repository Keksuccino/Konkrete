package de.keksuccino.persephone.markdown;

/**
 * What a list item starts with.
 */
public enum MarkdownListMarker {

    /** The text is no list item. */
    NONE,
    /** {@code - } */
    DASH,
    /** {@code + } */
    PLUS,
    /** {@code * } */
    ASTERISK,
    /** {@code ~ } */
    TILDE,
    /** {@code 1. } or {@code 1) } */
    NUMBER

}
