/**
 * Reads font files and finds the right font for a text. {@link de.keksuccino.persephone.media.subtitle.font.FontSource} is for everybody who has fonts for subtitles, the rest is only for the subtitle renderers.<br><br>
 *
 * The way from the name of a font to the shape of a character:
 * <ol>
 *     <li>{@code SubtitleFonts.select} looks for the name in the fonts of the video and the script, then in {@code SystemFonts}. If nobody has it, one of the {@code BundledFonts} is the replacement. The result is a {@code FontSelection}
 *     with all fonts of the family, the best one for the weight and italic first.</li>
 *     <li>{@code FontSelection.find} chooses the font for a single character: the main one, another one of the family, one of the {@code BundledFonts}, or any font of the system that has it. The result is a {@code SelectedFont},
 *     which also tells if bold and italic have to be faked.</li>
 *     <li>{@code OpenTypeFont.getGlyph} finds the number of the glyph in the {@code CharacterMap}. After that, the text shaper can replace it by others, for example by a ligature.</li>
 *     <li>{@code OpenTypeFont.getOutline} reads the shape out of {@code TrueTypeGlyphs} or {@code CffGlyphs}, the two formats for them.</li>
 * </ol>
 *
 * {@code OpenTypeFont} is one font of a file, {@code FontDirectory} knows where its tables are. Everything gets read when it's needed for the first time, because videos come with many fonts that they hardly use. All fonts are
 * untrusted: a {@code FontTable} never reads behind its end, and everything that a file can make large or slow has a limit.<br><br>
 *
 * <b>The terms that all classes use:</b>
 * <ul>
 *     <li><b>Table:</b> a part of a font file with a name of 4 characters. The most important ones are {@code cmap} (which glyph belongs to a character), {@code glyf} or {@code CFF} (the shapes of
 *     the glyphs), {@code hmtx} (their advances), {@code name} (the names of the font) and {@code OS/2} (its weight and many sizes). The OpenType specification describes all of them.</li>
 *     <li><b>Glyph:</b> a shape with a number. Most glyphs belong to a character, others are for example ligatures. Glyph 0 stands for all characters that the font doesn't have, and normally is a
 *     box.</li>
 *     <li><b>Units of the font and em square:</b> a font has its own coordinates. Its letters get designed in a square, the em square, and every font decides on its own how many units this square
 *     has, often 1000 or 2048. To get pixels, everything has to be multiplied with a scale that depends on the size of the text.</li>
 *     <li><b>Baseline:</b> the line that letters stand on. It has the height 0.</li>
 *     <li><b>Advance:</b> how far the start of the next glyph is away from the start of this one.</li>
 *     <li><b>Bearing:</b> how far the left edge of the shape is away from the start of its glyph.</li>
 *     <li><b>Hinting:</b> instructions in a font that fit its glyphs to the pixels of small text. They get ignored, except for the few fonts that {@code StrokeFonts} finds.</li>
 * </ul>
 *
 * Works with TrueType and OpenType fonts, collections of them, WOFF and WOFF2. Variable fonts always have their default look. Fonts that only have images and the formats from before OpenType (Type 1 and suitcases of
 * Macintosh) don't work.
 */
package de.keksuccino.persephone.media.subtitle.font;
