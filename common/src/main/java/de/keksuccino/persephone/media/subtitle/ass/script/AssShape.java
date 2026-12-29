package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;

/**
 * The shape of a drawing or a clip. Shapes with the same text are the same object if they get used close to each other, also in different events, so the object is a good key for caches.
 *
 * @param outline In the units of the drawing, without any scale. All coordinates are multiples of 1/64. Nobody is allowed to change it.
 * @param width Width of the box around all points of the drawing. That's more than the box of the outline: points without lines count too, like a lonely {@code m}, and so do the control points of B-splines, which
 * don't exist in the outline anymore. This is how much space a drawing needs in the text.
 * @param height Height of the same box. The bottom edge of this box is on the baseline of the text, and the Y coordinate 0 of the outline is this far above of it, no matter where the box starts.
 */
public record AssShape(@NotNull Outline outline, double width, double height) {
}
