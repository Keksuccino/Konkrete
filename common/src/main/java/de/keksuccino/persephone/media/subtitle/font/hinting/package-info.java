/**
 * Runs the instructions of TrueType fonts. They exist to fit glyphs to the pixels of small text, which nobody needs here. But a few old fonts for East Asian languages use them to put the strokes of
 * their characters together, so without them, their characters are broken.<br><br>
 *
 * {@link de.keksuccino.persephone.media.subtitle.font.hinting.GlyphFitter} is the class that others use. {@link de.keksuccino.persephone.media.subtitle.font.hinting.Interpreter} runs the programs,
 * and has their stack, their jumps and their calculations. {@link de.keksuccino.persephone.media.subtitle.font.hinting.PointInstructions} does everything that measures and moves points,
 * {@link de.keksuccino.persephone.media.subtitle.font.hinting.GlyphZone} has these points, and {@link de.keksuccino.persephone.media.subtitle.font.hinting.GraphicsState} the settings.<br><br>
 *
 * <b>How it works:</b> a font has a program that defines functions (the table <code>fpgm</code>), one that prepares everything for a size (<code>prep</code>), and one for every glyph. Their
 * instructions are single bytes that take numbers from a stack, and most of them move points of the glyph. The OpenType specification describes all of them in "The TrueType Instruction Set". Names
 * like MIRP in the docs are the short names from there.<br><br>
 *
 * <b>The terms that all classes use:</b>
 * <ul>
 *     <li><b>Zone:</b> a list of points. One zone has the points of the glyph. The other one, the "twilight zone", has points that aren't part of any shape, and only help programs with their
 *     calculations.</li>
 *     <li><b>Phantom points:</b> four more points behind the ones of the glyph. They stand for its start and its end, in horizontal and in vertical text.</li>
 *     <li><b>Projection vector and freedom vector:</b> two directions. Positions and distances get measured along the projection vector, and points move along the freedom vector. Both are the X axis
 *     at the start of a program.</li>
 *     <li><b>Reference points:</b> three points that a program remembers. Most instructions place a point relative to one of them.</li>
 *     <li><b>Control values:</b> lengths that belong to the complete font, for example the thickness of its strokes (the table <code>cvt</code>). Strokes with the same control value get exactly the
 *     same size.</li>
 *     <li><b>Storage:</b> memory for the own numbers of the programs.</li>
 *     <li><b>Touched points:</b> the ones that an instruction moved. In the end, the instruction IUP moves all others, so that they fit to the touched ones.</li>
 * </ul>
 *
 * The numbers of this package are lengths in 1/64 pixels (called F26Dot6 in the specification), if nothing else is written there.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.font.hinting;

import org.jetbrains.annotations.ApiStatus;
