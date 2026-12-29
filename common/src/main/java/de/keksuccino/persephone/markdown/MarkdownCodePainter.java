package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.rendering.GuiFills;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Measures and draws what is behind code: the background of inline code and the panel of a code block.
 */
final class MarkdownCodePainter {

    private MarkdownCodePainter() {
    }

    /**
     * Returns the space the first line of a code block keeps free above its text, and the last one below it.
     */
    static float getBlockPaddingVertical(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.scaled(renderer.style.codeBlockPaddingVertical.get());
    }

    /**
     * Draws the panel of the code block the given line is a part of. The panel covers all lines of the block, no matter which of them are visible.
     */
    static void renderBlock(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextLine line) {
        MarkdownRenderer renderer = line.renderer;
        MarkdownStyle style = renderer.style;
        MarkdownScaling scaling = renderer.scaling;
        MarkdownCodeContext context = line.fragments.getFirst().code;
        MarkdownTextFragment start = context.getStart();
        MarkdownTextFragment end = context.getEnd();
        if ((start.line == null) || (end.line == null)) return;
        float inset = scaling.sized(style.blockEdgeInset.get());
        float pixel = scaling.sized(1.0F);
        float radius = MarkdownPaint.cornerRadius(renderer, style.codeCornerRadius.get());
        float minX = renderer.x + scaling.padding();
        float maxX = renderer.x + renderer.getMeasuredWidth() - scaling.padding() - inset;
        float minY = start.line.getRenderY();
        float maxY = end.line.getRenderY() + end.line.lineHeight - inset;
        MarkdownPaint.box(graphics, renderer, minX, minY, maxX, maxY, radius, renderer.getRenderColor(style.codeBlockBackgroundColor));
        if (style.codeBlockInnerShadowColor.isSet()) {
            // The shadow the upper edge of the frame throws onto the panel
            GuiFills.fill(graphics, minX + pixel, minY + pixel, maxX - pixel, minY + (pixel * 2), renderer.getRenderColor(style.codeBlockInnerShadowColor));
        }
        MarkdownPaint.frame(graphics, renderer, minX, minY, maxX, maxY, pixel, radius, renderer.getRenderColor(style.codeBlockFrameTopColor), renderer.getRenderColor(style.codeBlockFrameBottomColor));
    }

    /**
     * Draws the background of inline code if the fragment at the given index is the first one of that code in its line or table cell. It covers all fragments the code has in there.
     *
     * @param fragments The fragments of the line or cell. The ones of the same code always follow each other.
     */
    static void renderInline(@NotNull GuiGraphicsExtractor graphics, @NotNull List<MarkdownTextFragment> fragments, int index) {
        MarkdownTextFragment start = fragments.get(index);
        MarkdownCodeContext code = start.code;
        if ((code == null) || code.block || ((index > 0) && (fragments.get(index - 1).code == code)) || (start.getScale() <= 0.0F)) return;
        int last = index;
        while (((last + 1) < fragments.size()) && (fragments.get(last + 1).code == code)) last++;
        MarkdownTextFragment end = fragments.get(last);
        MarkdownRenderer renderer = start.renderer;
        MarkdownPaint.box(graphics, renderer, start.x, getInlineTop(start), getInlineRight(end), getInlineBottom(start), MarkdownPaint.cornerRadius(renderer, renderer.style.codeCornerRadius.get()), renderer.getRenderColor(renderer.style.inlineCodeBackgroundColor));
    }

    /**
     * Returns the top edge of the background of inline code, for any fragment that the code has in the line.<br>
     * The background belongs to the text, so it follows everything that moves the text inside its line. It starts above the upper case letters and not above the line,
     * because most smooth fonts have much more space there than below their letters, and the code would look too low in its background.
     */
    static float getInlineTop(@NotNull MarkdownTextFragment fragment) {
        MarkdownFontMetrics metrics = fragment.renderer.textFont.metrics();
        return fragment.getTextY() + ((metrics.baseline() - metrics.capHeight()) * fragment.getScale()) - fragment.renderer.scaling.sized(fragment.renderer.style.inlineCodePaddingTop.get());
    }

    static float getInlineBottom(@NotNull MarkdownTextFragment fragment) {
        return fragment.getTextY() + fragment.getTextHeight() + fragment.renderer.scaling.sized(fragment.renderer.style.inlineCodePaddingBottom.get());
    }

    /**
     * Returns the right edge of the background of inline code. It is behind the text and its padding, but a space at the end of the text is not part of it.
     *
     * @param end The last fragment that the code has in this line or table cell.
     */
    static float getInlineRight(@NotNull MarkdownTextFragment end) {
        MarkdownRenderer renderer = end.renderer;
        float right = end.x + end.getRenderWidth();
        if (end.text.endsWith(" ")) right -= renderer.layout.getSpaceWidth() * end.getScale();
        if (renderer.style.trimGlyphSpacing.get()) right -= renderer.textFont.metrics().glyphSpacing() * end.getScale();
        return right;
    }

}
