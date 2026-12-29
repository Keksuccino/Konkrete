package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;

/**
 * A shape in the middle of the text, made with {@code \p}. It gets placed like a character that is as wide and high as the shape.
 *
 * @param index Index of its {@link AssLine#DRAWING} in {@link AssLine#getCharacters()}.
 * @param scale What the coordinates of the shape have to get multiplied with, to get units of the script. 1 for {@code \p1}, 0.5 for {@code \p2}, 0.25 for {@code \p3} and so on. 0 for values that are too large.
 * @param baselineOffset The value of {@code \pbo} without its fraction, in the units of the shape: how far the shape gets moved down.
 */
public record AssDrawing(int index, @NotNull AssShape shape, double scale, int baselineOffset) implements AssItem {
}
