/**
 * Text in GUIs that stays sharp at every size and GUI scale, with fonts from normal font files.
 *
 * <p>Where to start:</p>
 * <ul>
 *     <li>{@link de.keksuccino.persephone.rendering.font.SmoothTextRenderer} draws and measures text in a single call. The right one for labels and everything else that only gets drawn.</li>
 *     <li>{@link de.keksuccino.persephone.rendering.font.SmoothText} is for text that people can click on, select or edit, and for long texts.</li>
 *     <li>{@link de.keksuccino.persephone.rendering.font.TextSettings} define how both of them draw text: its size, alignment, maximum width, outline and more.</li>
 *     <li>{@link de.keksuccino.persephone.rendering.font.SmoothFonts} has the fonts that come with Persephone. {@link de.keksuccino.persephone.rendering.font.SmoothFont} is for fonts with files of
 *     your own, which come from a {@link de.keksuccino.persephone.rendering.font.FontFile}.</li>
 *     <li>{@link de.keksuccino.persephone.rendering.icon.IconFont} is for fonts that contain icons.</li>
 * </ul>
 *
 * <p>Everything else is internal, and the rest of this is only for people who work on it. These words show up everywhere:</p>
 * <ul>
 *     <li>Glyph: a single picture in a font file. It isn't the same as a character, because some characters need multiple glyphs, and some glyphs show multiple characters.</li>
 *     <li>Face: a single font file. A font can have many of them.</li>
 *     <li>Cluster: what people see as one character, like an emoji, even if it consists of multiple codepoints.</li>
 *     <li>Shaping: finding the glyphs for a text and their positions.</li>
 *     <li>Advance: the distance from a glyph to the next one.</li>
 *     <li>Em: the text size. Values in em, or "compared to the text size", have to get multiplied with it.</li>
 *     <li>Baseline: the line that letters stand on.</li>
 * </ul>
 *
 * <p>The way of a text to the screen:</p>
 * <ol>
 *     <li>{@code TextContent} contains the codepoints of the text with a style for each of them.</li>
 *     <li>{@code VisualText} splits text with letters from right to left into lines and changes its order. Most text skips this step.</li>
 *     <li>{@code TextShaper} finds a file for every cluster, lets AWT turn the characters into glyphs, and splits them into lines with the {@code LineBreaker}.</li>
 *     <li>{@code GlyphLayout} is the result. Its positions are relative to the text size, so it works for every size. {@code LayoutCache} remembers it for {@code SmoothTextRenderer}, and
 *     {@code SmoothText} keeps its own one.</li>
 *     <li>{@code TextPainter} draws the layout. {@code TextMesh} turns it into rectangles for the current pose and GUI scale. Their glyphs come from the textures of the {@code GlyphAtlas}, and
 *     {@code GlyphRasterizer} draws the ones that are missing there.</li>
 *     <li>{@code TextRenderState} gives the rectangles of one texture to the game. {@code MeshCache} remembers them for the next frame.</li>
 * </ol>
 *
 * <p>The way of a file into the memory: {@code FontFile} only knows where it is, {@code FaceLoader} loads it and shares it between all fonts that use it, and {@code LoadedFace} is the result.
 * {@code ColorGlyphReader} and the package {@code color} read its colored emojis.</p>
 *
 * <p>{@code FontFamily} is everything that a font has in memory while something uses it, with one {@code FontFace} for each of its files. {@code FontLifecycle} frees fonts that nothing used for a
 * while, and loads the ones that are in use again after resource reloads.</p>
 */
package de.keksuccino.persephone.rendering.font;
