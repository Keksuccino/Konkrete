package de.keksuccino.persephone.markdown.style;

/**
 * The shapes of the markers in front of list items, and of the ornament of a separator. How big they are depends on their kind:
 * <ul>
 *     <li>Squares, discs and rings are as big as {@link MarkdownStyle#listMarkerSize}.</li>
 *     <li>Pixel art is made of 5 by 5 pixels, and no option changes that.</li>
 *     <li>Icons are as tall as a capital letter of the text.</li>
 * </ul>
 * As ornament of a separator, everything except for pixel art is as big as {@link MarkdownStyle#separatorOrnamentSize}. All of them grow with the text.
 */
public enum MarkdownMarkerShape {

    NONE,
    /** A filled square. */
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
    /** A smooth filled circle. */
    DISC,
    /** A smooth circle that is only a line, with nothing in it. */
    RING,
    /** A smooth icon: a plus sign. */
    ICON_ADD,
    /** A smooth icon: a minus sign. */
    ICON_REMOVE,
    /** A smooth icon: a pen. */
    ICON_EDIT,
    /** A smooth icon: a star. */
    ICON_STAR

}
