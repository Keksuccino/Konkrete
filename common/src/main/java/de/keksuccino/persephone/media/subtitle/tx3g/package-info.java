/**
 * Draws 3GPP Timed Text (3GPP TS 26.245), the text format of most subtitle tracks in MP4 files, and the text of QuickTime files that it was made from.<br><br>
 *
 * The demuxer gives a {@link TimedTextSetup} for the whole track and a {@link TimedTextPacket} for every sample. From there on, it goes like this:
 * <ul>
 *     <li>{@link SampleEntry} and {@link TextSample} read them. A sample is a text with boxes behind it, which change the look of some of its characters.</li>
 *     <li>{@link TextPlacement} decides if a subtitle looks like all others, or if somebody has chosen a place for it. That matters a lot, because all files contain a place, a size and colors, but in
 *     most of them it's only what a program writes by default.</li>
 *     <li>{@link TextWriter} writes the text with the tags of an ASS script, and {@link TimedTextConverter} adds it to the script.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.AssRenderer} draws the script.</li>
 * </ul>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.ApiStatus;
