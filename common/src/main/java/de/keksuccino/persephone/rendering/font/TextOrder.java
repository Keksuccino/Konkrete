package de.keksuccino.persephone.rendering.font;

/**
 * The order in which a {@link TextContent} has its characters. Only makes a difference for text with languages that get read from right to left, like Arabic and Hebrew.
 */
enum TextOrder {

    /**
     * From the left side of the screen to the right one, which is the order text gets drawn in. Words in Arabic and Hebrew start with their last letter, and marks like vowel points are in front of the letter they belong to.
     */
    VISUAL,
    /** The order text gets read in. It has to get split into lines like this, and {@link VisualText} changes the order afterwards. */
    READING,
    /** The order text got typed in, but it gets drawn from left to right anyway, so the characters of a text field stay where they are. */
    TYPED

}
