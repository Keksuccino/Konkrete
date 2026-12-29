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
 * Works with TrueType and OpenType fonts, collections of them, and WOFF. Variable fonts always have their default look. Fonts that only have images, WOFF2 and the formats from before OpenType (Type 1 and suitcases of Macintosh)
 * don't work.
 */
package de.keksuccino.persephone.media.subtitle.font;
