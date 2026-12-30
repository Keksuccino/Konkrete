/**
 * Finds out where everything in a cue is, and where the cue is in the video (section 7 of the WebVTT specification).
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout.ContentBuilder} makes one text out of the tree of a cue.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout.ContentShaper} finds the glyphs of all characters.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout.LineSplitter} finds out where lines have to end.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout.LineComposer} puts the glyphs of every line at their places, and {@link de.keksuccino.persephone.media.subtitle.vtt.layout.LineMetrics} tells how high the line is. The result is a
 *     {@link de.keksuccino.persephone.media.subtitle.vtt.layout.CueBox}.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout.CuePlacer} finds a place that no other cue needs.</li>
 * </ol>
 *
 * {@link de.keksuccino.persephone.media.subtitle.vtt.layout.CueLayout} does the first four steps. All of them work as if the text were horizontal. Vertical lines get turned at the very end, see
 * {@link de.keksuccino.persephone.media.subtitle.vtt.layout.CueBox#getLineOffset}.<br><br>
 *
 * Everything vertical is rounded to whole pixels, so that areas behind the text are sharp and have no gaps. Positions along a line stay exact.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.vtt.layout;

import org.jetbrains.annotations.ApiStatus;
