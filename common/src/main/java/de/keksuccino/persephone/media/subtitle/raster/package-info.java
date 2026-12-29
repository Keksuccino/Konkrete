/**
 * Draws shapes: outlines get filled or stroked into masks, masks get blurred and combined, and a canvas turns them into finished images. Knows nothing about the formats of subtitles.<br><br>
 *
 * All coordinates are pixels with X to the right and Y down. The point (0, 0) is the top left corner of the first pixel, not its center, so a rectangle from (0, 0) to (1, 1) covers exactly this pixel.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.ApiStatus;
