/**
 * Reads scripts in the formats Advanced SubStation Alpha (ASS) and SubStation Alpha (SSA), and compiles the text of their events. Nothing in here draws anything.
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssParser} makes an {@link de.keksuccino.persephone.media.subtitle.ass.script.AssScript} out of a file or a track of a video.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssEvents} finds the {@link de.keksuccino.persephone.media.subtitle.ass.script.AssEvent}s that are visible at a time.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssLine} is the compiled text of an event, a list of {@link de.keksuccino.persephone.media.subtitle.ass.script.AssItem}s.</li>
 * </ul>
 *
 * <b>The format.</b> A script is a text file with several sections. This one has a spoken text with two lines, a sign, karaoke and a drawing:
 *
 * <pre>{@code
 * [Script Info]
 * ScriptType: v4.00+
 * PlayResX: 640
 * PlayResY: 360
 *
 * [V4+ Styles]
 * Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, Outline, Alignment, MarginV
 * Style: Default,Noto Sans,28,&H00FFFFFF,&H00808080,&H00000000,2,2,20
 * Style: Sign,Noto Sans,20,&H0000FFFF,&H00000000,&H00000000,1,5,0
 *
 * [Events]
 * Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
 * Dialogue: 0,0:00:01.00,0:00:03.50,Default,,0,0,0,,Did you hear that?\NIt came from {\i1}below{\i0}.
 * Dialogue: 1,0:00:02.00,0:00:06.00,Sign,,0,0,0,,{\pos(320,60)\fad(300,300)}Old mine
 * Dialogue: 0,0:00:07.00,0:00:09.00,Default,,0,0,0,,{\k50}Dig {\k50}dig {\k100}dig!
 * Dialogue: 0,0:00:10.00,0:00:12.00,Sign,,0,0,0,,{\pos(320,180)\p1}m 0 0 l 40 0 40 20 0 20
 * }</pre>
 * <ul>
 *     <li><b>Units:</b> {@code PlayResX} and {@code PlayResY} are the size of the coordinate system of the script. It covers the whole video, no matter how large that is, and nearly all positions and
 *     sizes are in its units.</li>
 *     <li><b>Style:</b> a look with a name, which events can use. The {@code Format} line tells which fields the lines after it have. Missing ones get default values.</li>
 *     <li><b>Event:</b> a {@code Dialogue} line, which is a text with a start, an end and a style. Times are hours, minutes, seconds and hundredths of a second. The text is the last field, so it can
 *     have commas. Many events can be visible at the same time, and the ones with a higher <b>layer</b> are in front.</li>
 *     <li><b>Tag:</b> a command in braces that starts with a backslash and changes the look of the text after it, like {@code {\i1}} for italic. Everything else in braces is a comment.
 *     {@link de.keksuccino.persephone.media.subtitle.ass.script.AssTagType} describes all of them. {@code \N} is a line break and needs no braces.</li>
 *     <li><b>Drawing:</b> a shape made of lines and curves in the middle of the text. {@code \p1} turns all text after it into drawings, until {@code \p0}.
 *     {@link de.keksuccino.persephone.media.subtitle.ass.script.DrawingParser} describes the commands.</li>
 *     <li><b>Karaoke:</b> text that changes its color syllable by syllable. The number of {@code \k} is how long a syllable lasts, in hundredths of a second.</li>
 *     <li><b>Colors</b> are {@code &HAABBGGRR} with an alpha of 0 for opaque, so the first style is white and the second one is yellow.</li>
 * </ul>
 *
 * Scripts can also have a {@code [Fonts]} section with whole font files as text. Video files have everything in front of the events only once, and every event is a packet of its own, see
 * {@link de.keksuccino.persephone.media.subtitle.ass.script.AssScript#addPacket(byte[], int, int, long, long)}. SSA is the older version of the format, with other fields and numbers for some
 * values.<br><br>
 *
 * There is no complete specification of these formats. What counts is how the common players understand broken values, because many scripts only look right with it.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.ApiStatus;
