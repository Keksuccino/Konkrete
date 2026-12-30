/**
 * Turns the finished layout of a WebVTT cue into a list of masks and rectangles, the {@link de.keksuccino.persephone.media.subtitle.vtt.paint.CuePicture}. {@link de.keksuccino.persephone.media.subtitle.vtt.paint.CuePainter} knows the order of
 * everything, and the other classes each know one kind of thing: {@link de.keksuccino.persephone.media.subtitle.vtt.paint.MaskPainter} the text and all shadows, {@link de.keksuccino.persephone.media.subtitle.vtt.paint.DecorationPainter} the lines
 * below, above and through the text, {@link de.keksuccino.persephone.media.subtitle.vtt.paint.BackgroundPainter} the colors and gradients behind it, and {@link de.keksuccino.persephone.media.subtitle.vtt.paint.OutlinePainter} the outlines around
 * elements.<br><br>
 *
 * The picture stays the same as long as the cue does. If only its place changes, the same picture gets drawn somewhere else. The {@link de.keksuccino.persephone.media.subtitle.vtt.paint.FrameBudget} makes sure that a strange style sheet can't
 * block everything.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.vtt.paint;

import org.jetbrains.annotations.ApiStatus;
