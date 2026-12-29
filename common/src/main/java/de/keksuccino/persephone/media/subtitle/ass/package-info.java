/**
 * Turns a parsed script into images. {@link de.keksuccino.persephone.media.subtitle.ass.AssRenderer} is the only class that others need. It explains the steps from an event to its image, and there is one class for each of them.<br><br>
 *
 * Positions and sizes of glyphs are whole numbers of 1/64 pixels of the screen, with X to the right and Y down. Most of the unusual ways of rounding in this package decide about where a text ends up, so they must not get simplified.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.ApiStatus;
