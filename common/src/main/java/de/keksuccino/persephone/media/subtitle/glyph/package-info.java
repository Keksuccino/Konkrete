/**
 * Turns the glyphs of fonts into masks, for all subtitle renderers that draw text. Knows nothing about their formats.
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.glyph.ShapeCache} takes the outline of a glyph out of its font, makes it bold or italic if the font can't do that, and adds borders and lines. The result is a
 *     {@link de.keksuccino.persephone.media.subtitle.glyph.ShapeOutline}, which has the same size for all sizes of the text.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.glyph.MaskTransform} is where and how large a shape gets drawn. It gets rounded, so that nearly equal ones become the same.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks} draws a shape with a transform. The same letter with the same size only gets drawn once.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.glyph.ShapePainter} does that for all glyphs of a <b>segment</b>, which is a piece of text that gets drawn at once, together with their borders.
 *     {@link de.keksuccino.persephone.media.subtitle.glyph.SegmentComposer} combines the masks, blurs them and adds the shadow, like a {@link de.keksuccino.persephone.media.subtitle.glyph.SegmentFilter} tells it. The result is a
 *     {@link de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks}.</li>
 * </ol>
 *
 * {@link de.keksuccino.persephone.media.subtitle.glyph.MemoryCache} decides how long shapes and masks stay in the memory, and {@link de.keksuccino.persephone.media.subtitle.glyph.MaskBudget} how much of it the visible ones can use. The pixels of everything here are the ones of the screen, with X to the right and Y down.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.glyph;

import org.jetbrains.annotations.ApiStatus;
