package de.keksuccino.persephone.markdown.style;

/**
 * The shapes of the markers in front of list items, and of the ornament of a separator.
 */
public enum MarkdownMarkerShape {

    NONE,
    /** A filled square as big as the marker size of the style. */
    SQUARE,
    /** Pixel art: a triangle that points at the item, like the cursor of a game menu. */
    CURSOR,
    /** Pixel art: a smaller triangle. */
    CURSOR_SMALL,
    /** Pixel art: a dot of 2 by 2 pixels. */
    DOT,
    /** Pixel art: a plus sign. */
    PLUS,
    /** Pixel art: a minus sign. */
    MINUS,
    /** Pixel art: a wave, like a tilde. */
    WAVE,
    /** Pixel art: a star. */
    STAR,
    /** Pixel art: a diamond. */
    DIAMOND,
    /** A smooth filled circle as big as the marker size of the style. */
    DISC,
    /** A smooth circle line as big as the marker size of the style. */
    RING,
    /** A smooth icon: a plus sign. Icons are as tall as a capital letter of the text. */
    ICON_ADD,
    /** A smooth icon: a minus sign. */
    ICON_REMOVE,
    /** A smooth icon: a pen. */
    ICON_EDIT,
    /** A smooth icon: a star. */
    ICON_STAR

}
