package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;

/**
 * The area behind the text of an element in one line. It has the height of the font, not the one of the line. An element can have several ones in the same line if text of another direction is between them.
 *
 * @param left In the direction of the line, in pixels.
 * @param top Relative to the top edge of the line, in whole pixels.
 * @param fontTop Like the top, but only for the font of the element itself. Other fonts in it can need more space. Lines through or below the text depend on it.
 */
public record ElementBox(@NotNull LineBox line, @NotNull CueNode element, double left, double right, int top, int bottom, int fontTop) {
}
