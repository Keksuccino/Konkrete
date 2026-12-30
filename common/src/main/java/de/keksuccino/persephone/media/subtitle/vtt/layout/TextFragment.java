package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;

/**
 * Characters next to each other in one line that have the same font and come from the same text node, so they get drawn together.
 *
 * @param left Where the first character starts in the direction of the line, in pixels.
 * @param baseline Distance of the baseline to the top edge of the line, in whole pixels. For upright characters, it's the middle of the line.
 * @param upright If the glyphs stand upright in vertical text. Everything else turns together with its line.
 * @param ideographic If the characters are Chinese, Japanese, Korean or similar. Lines below the text have no gaps for them.
 * @param scaleX How much narrower the glyphs get. Only for characters that stand next to each other in vertical text, otherwise 1.
 * @param glyphs The numbers of the glyphs in their font.
 * @param x Where the origin of every glyph is in the direction of the line, in pixels.
 * @param y How far the origin of every glyph is below the baseline, in pixels. For upright glyphs, it's how far it is on the right of the middle of the line.
 */
public record TextFragment(@NotNull LineBox line, @NotNull CueNode node, @NotNull SelectedFont font, double size, double left, double right, int baseline, boolean upright, boolean ideographic, double scaleX, int @NotNull [] glyphs, double @NotNull [] x, double @NotNull [] y) {
}
