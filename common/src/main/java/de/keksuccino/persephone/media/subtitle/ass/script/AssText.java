package de.keksuccino.persephone.media.subtitle.ass.script;

/**
 * Text between two blocks of tags. Never empty. Blocks that contain nothing but comments don't split the text.
 *
 * @param start Index of the first character in {@link AssLine#getCharacters()}.
 * @param end Index after the last character.
 */
public record AssText(int start, int end) implements AssItem {
}
