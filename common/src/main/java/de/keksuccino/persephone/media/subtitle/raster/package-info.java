/**
 * Draws shapes and turns them into images, without the graphics card. Knows nothing about the formats of subtitles.<br><br>
 *
 * The way from a shape to an image:
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.raster.Outline} is the shape, made of lines and curves.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.raster.OutlineStroker} makes another outline that also covers a border around the shape, if it needs one.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.raster.Rasterizer} fills an outline. The result is a {@link de.keksuccino.persephone.media.subtitle.raster.Mask} with the coverage of every
 *     pixel.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.raster.Blur} and {@link de.keksuccino.persephone.media.subtitle.raster.MaskOperations} blur, move and combine masks, if that's necessary.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.raster.Canvas} draws all masks of a frame with their colors, and splits the frame into a few images.</li>
 * </ol>
 *
 * Everything that isn't a subtitle normally only needs an outline, the rasterizer and a mask, and puts the colors on its own pixels by itself. All of these classes keep their memory for the next use,
 * so keep the objects, but only use them in one thread at a time.<br><br>
 *
 * <b>Coverage</b> is how much of a pixel is inside of a shape, from 0 (nothing) to 255 (everything). Pixels at the edge are in between, which makes it look smooth.<br><br>
 *
 * <b>The nonzero rule</b> decides what is inside of an outline with several contours. Every contour that goes around a point counts 1 for it, or -1 if it goes in the other direction. The sum is the
 * winding number, and the point is inside if it isn't 0. So contours with the same direction become one shape where they overlap, and one with the opposite direction cuts a hole into the
 * others.<br><br>
 *
 * All coordinates are pixels with X to the right and Y down. The point (0, 0) is the top left corner of the first pixel, not its center, so a rectangle from (0, 0) to (1, 1) covers exactly this pixel.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.ApiStatus;
