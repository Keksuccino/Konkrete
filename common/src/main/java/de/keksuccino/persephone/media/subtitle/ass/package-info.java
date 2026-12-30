/**
 * Turns a parsed script into images. {@link de.keksuccino.persephone.media.subtitle.ass.AssRenderer} is the only class that others need. {@link de.keksuccino.persephone.media.subtitle.ass.script}
 * reads scripts, and explains the format with an example: styles, events, layers, tags, drawings and karaoke. This package also uses these words:
 * <ul>
 *     <li><b>Placed events</b> or <b>signs</b> are tied to a place in the video, for example by a position, a clip or an effect. All others are <b>dialogue</b>, which can use the bars around the
 *     video.</li>
 *     <li><b>Collision:</b> an event that would cover another one of the same layer moves up or down, as long as none of its tags turns that off.</li>
 *     <li><b>Clip:</b> a rectangle or a shape. The event is only visible inside of it, or only outside of it if the clip is inverse.</li>
 *     <li><b>Sung</b> is the part of a karaoke text whose time has come.</li>
 *     <li><b>Mask:</b> how much of every pixel is covered by a shape, from 0 to 255. It only gets a color when it gets drawn, so a text that changes its color can keep its masks.</li>
 * </ul>
 *
 * <b>The way from an event to pixels.</b> Everything that belongs to a visible event is in its {@link de.keksuccino.persephone.media.subtitle.ass.VisibleEvent}. {@link de.keksuccino.persephone.media.subtitle.ass.EventRenderer} does
 * the steps 1 to 5 for every event, but only the ones whose input has changed since the last frame:
 * <ol>
 *     <li><b>State:</b> {@link de.keksuccino.persephone.media.subtitle.ass.TagInterpreter} applies all tags for the current time. The result is an {@link de.keksuccino.persephone.media.subtitle.ass.EventState} with a
 *     {@link de.keksuccino.persephone.media.subtitle.ass.TextRun} for every piece of text between tags.</li>
 *     <li><b>Glyphs:</b> {@link de.keksuccino.persephone.media.subtitle.ass.LineShaper} finds the fonts and the {@link de.keksuccino.persephone.media.subtitle.ass.Glyph}s of the text. They don't have a size yet.</li>
 *     <li><b>Layout:</b> {@link de.keksuccino.persephone.media.subtitle.ass.LineLayout} gives them a size, breaks lines, and puts everything next to each other. It also finds the
 *     {@link de.keksuccino.persephone.media.subtitle.ass.Segment}s: neighboring characters that look the same, so they get drawn together. A segment can have several runs, and a run can have several segments.
 *     {@link de.keksuccino.persephone.media.subtitle.ass.KaraokeTimer} tells which of them are sung already.</li>
 *     <li><b>Place:</b> {@link de.keksuccino.persephone.media.subtitle.ass.EventPlacement} puts the text on the screen with the help of {@link de.keksuccino.persephone.media.subtitle.ass.ScreenGeometry}.</li>
 *     <li><b>Masks:</b> {@link de.keksuccino.persephone.media.subtitle.ass.SegmentPainter} makes the masks of every segment. {@link de.keksuccino.persephone.media.subtitle.glyph.ShapeCache} has the outlines of glyphs and borders,
 *     {@link de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks} draws single ones at their place, and {@link de.keksuccino.persephone.media.subtitle.glyph.SegmentComposer} combines them, blurs them and adds the shadow. The result
 *     is a {@link de.keksuccino.persephone.media.subtitle.ass.PaintedSegment}: masks with a position and colors.</li>
 *     <li><b>Collisions:</b> {@link de.keksuccino.persephone.media.subtitle.ass.CollisionResolver} looks at all events together and moves dialogue that would cover other dialogue.</li>
 *     <li><b>Drawing:</b> {@link de.keksuccino.persephone.media.subtitle.ass.EventDrawer} draws the masks with their clips on the {@link de.keksuccino.persephone.media.subtitle.raster.Canvas}, which blends them into images.</li>
 * </ol>
 *
 * <b>Why most frames are cheap:</b> a state knows how long it stays the same. If something changes, two states get compared: other colors need no new masks, movements need no new layout, and other sizes need no new glyphs. All
 * masks are in caches, and {@link de.keksuccino.persephone.media.subtitle.glyph.MaskTransform} rounds how something gets drawn, so that nearly equal masks are the same one. A new tag or a new field of a style has to be added to the
 * right comparison in {@link de.keksuccino.persephone.media.subtitle.ass.TextStyle}, otherwise its animation stands still.<br><br>
 *
 * Positions and sizes of glyphs are whole numbers of 1/64 pixels of the screen, with X to the right and Y down. Most of the unusual ways of rounding in this package decide about where a text ends up, so they must not get simplified.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.ApiStatus;
