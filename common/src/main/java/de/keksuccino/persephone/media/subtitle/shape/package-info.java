/**
 * Turns text into positioned glyphs. Only for the subtitle renderers, everything in here can change at any time.<br><br>
 *
 * The way of a text through these classes:
 * <ol>
 *     <li>{@link BidiText} finds out in which direction every character gets read, and to which script it belongs. The renderer splits the text into runs, which have one font, one direction and one
 *     script.</li>
 *     <li>{@link TextShaper} gets the runs one by one and does all of the following steps. What only depends on the font is in a {@link ShapingFont}, and what also depends on the script, the language
 *     and the options is in a {@link ShapePlan}, so both only get made once.</li>
 *     <li>{@link GlyphMapper} finds the glyph of every character. From here on, everything happens in a {@link de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer}.</li>
 *     <li>The font replaces glyphs, for example with ligatures or with the joined forms of Arabic letters. The rules for that are its features and lookups, see the package <code>opentype</code>. This
 *     happens in several stages, and between them, the shaper for the script can change the order of the glyphs, see the package <code>script</code>. Many fonts of macOS have tables of Apple for this
 *     and for the positions, and don't need a shaper for the script, see the package <code>aat</code>. {@link ShapePlan} decides which tables get used.</li>
 *     <li>The glyphs get their advances, and the font moves them: kerning, marks on letters, and letters that are connected. {@link MarkPlacer} does it for marks if the font doesn't know how.</li>
 *     <li>A {@link GlyphRun} gets the result, in the order on the screen.</li>
 * </ol>
 *
 * The number of glyphs and their order can change at every step. The cluster of a glyph tells which character it came from. Characters that can't be told apart anymore share one cluster.<br><br>
 *
 * <b>The glyphs in the buffer don't always go in the same direction as the text.</b> Fonts are made for the normal direction of a script. When a run goes in the other one, for example Latin letters
 * behind an invisible character that forces them to go from right to left, {@link TextShaper} turns the characters around before they get mapped to glyphs. That's why there are two directions:
 * <ul>
 *     <li><code>rightToLeft</code> is the direction of the text. Only in the package <code>opentype</code>, it's the one of the glyphs in the buffer.</li>
 *     <li><code>backwards</code> is the direction of the glyphs in the buffer. Only the state machines in the package <code>aat</code> use it for the direction in which they go through the
 *     buffer.</li>
 * </ul>
 *
 * Most scripts, like Latin, Cyrillic and Japanese, only need the general steps.<br><br>
 *
 * {@link LineBreaks} isn't part of this. It only looks at the characters of a text to find out where a line can end.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.shape;

import org.jetbrains.annotations.ApiStatus;
