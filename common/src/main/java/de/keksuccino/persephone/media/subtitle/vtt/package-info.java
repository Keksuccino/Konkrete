/**
 * Draws WebVTT subtitles like the <a href="https://www.w3.org/TR/webvtt1/">specification of the W3C</a> says it. {@link de.keksuccino.persephone.media.subtitle.vtt.VttRenderer} is the only class that others need. A file looks like this:
 *
 * <pre>{@code
 * WEBVTT
 *
 * STYLE
 * ::cue(b) { color: yellow }
 *
 * REGION
 * id:chat
 * lines:3
 * scroll:up
 *
 * NOTE This is a comment
 *
 * intro
 * 00:01.000 --> 00:04.500 line:0 position:20% align:left
 * <v Anna>This is <b>important</b>, <00:02.500>and this comes later
 * }</pre>
 *
 * These words are used by all classes:
 * <ul>
 *     <li><b>Cue:</b> a single subtitle with an ID, times, settings and a text. The ID and the settings are optional.</li>
 *     <li><b>Element:</b> a tag in the text with everything in it. Every cue has one element around its complete text, the root.</li>
 *     <li><b>Region:</b> a box with a fixed place, which several cues share. New ones can push the old ones up.</li>
 *     <li><b>Snap to lines:</b> the normal way to place a cue. The video has lines, and the cue takes the next free ones. Without that, its place is a percentage of the video.</li>
 * </ul>
 *
 * The way from the file to pixels goes through these packages:
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.file} reads files and packets, finds the visible cues, and turns their text into a tree.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.css} reads style sheets, and tells how every element looks.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.layout} makes the lines of a cue and finds a place for it.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.vtt.paint} makes the masks and rectangles that have to get drawn.</li>
 * </ol>
 *
 * {@link de.keksuccino.persephone.media.subtitle.vtt.CueStage} controls the last three. It remembers which cues are on the screen, because a cue keeps its place until it disappears, and it moves the cues in their regions.<br><br>
 *
 * <b>Where this isn't like the specification:</b> an area behind a text gets higher if some of its characters come from another font that needs more space, and the lines of a region do too. Otherwise, there would be gaps between the areas, and the
 * first line of a region would be cut off. Nothing gets loaded from other places, so the only background images are linear gradients, and there are no fonts from the web. The line {@code X-TIMESTAMP-MAP} of web streams gets ignored, because only the player of the stream knows
 * what it's relative to.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.vtt;

import org.jetbrains.annotations.ApiStatus;
