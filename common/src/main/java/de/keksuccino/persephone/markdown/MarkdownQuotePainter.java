package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownQuoteBarPosition;
import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;

/**
 * Measures and draws what marks a quote: the bar next to it and the panel behind it.<br>
 * Both cover all render lines of the quote, from its first to its last fragment, no matter which of the lines are visible.
 */
final class MarkdownQuotePainter {

    private MarkdownQuotePainter() {
    }

    /**
     * Returns the space the first line of a quote keeps free above its text.
     */
    static float getPaddingTop(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.sized(renderer.style.quotePaddingTop.get());
    }

    /**
     * Returns the space the last line of a quote keeps free below its text.
     */
    static float getPaddingBottom(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.sized(renderer.style.quotePaddingBottom.get());
    }

    /**
     * Draws the panel and the bar of the quote the given line is a part of.
     */
    static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextLine line) {
        MarkdownRenderer renderer = line.renderer;
        MarkdownStyle style = renderer.style;
        MarkdownScaling scaling = renderer.scaling;
        MarkdownQuoteContext context = line.fragments.getFirst().quote;
        MarkdownStyleOption.ColorOption background = getBackgroundColor(renderer, context);
        float top = getTop(context);
        float bottom = getBottom(context);
        if (background.isSet()) {
            float left = renderer.x + scaling.padding();
            float right = renderer.x + renderer.getMeasuredWidth() - scaling.padding();
            MarkdownPaint.box(graphics, renderer, left, top, right, bottom, MarkdownPaint.cornerRadius(renderer, style.quoteCornerRadius.get()), renderer.getRenderColor(background));
        }
        if (hasBar(context)) {
            float barX = getBarX(context);
            float barWidth = getBarWidth(renderer);
            // With smooth corners, the ends of the bar are round, and without, it is a plain rectangle
            MarkdownPaint.box(graphics, renderer, barX, top - scaling.sized(style.quoteBarOverhangTop.get()), barX + barWidth, bottom + scaling.sized(style.quoteBarOverhangBottom.get()), style.smoothCorners.get() ? MarkdownPaint.cornerRadius(renderer, barWidth / 2) : 0.0F, renderer.getRenderColor(getBarColor(renderer, context)));
        }
    }

    /**
     * Returns the color of the bar of the quote. A callout is a quote in the color of its type.
     */
    @NotNull
    static MarkdownStyleOption.ColorOption getBarColor(@NotNull MarkdownRenderer renderer, @NotNull MarkdownQuoteContext context) {
        MarkdownStyle.Callout callout = MarkdownCalloutPainter.getCallout(renderer, context);
        return (callout != null) ? callout.color : renderer.style.quoteBarColor;
    }

    /**
     * Returns the color of the panel behind the quote, which can be unset. A callout whose type has no panel color has the panel of normal quotes.
     */
    @NotNull
    static MarkdownStyleOption.ColorOption getBackgroundColor(@NotNull MarkdownRenderer renderer, @NotNull MarkdownQuoteContext context) {
        MarkdownStyle.Callout callout = MarkdownCalloutPainter.getCallout(renderer, context);
        return ((callout != null) && callout.backgroundColor.isSet()) ? callout.backgroundColor : renderer.style.quoteBackgroundColor;
    }

    /**
     * Returns where the first render line of the quote starts.
     */
    static float getTop(@NotNull MarkdownQuoteContext context) {
        return getLineY(context.getStart());
    }

    /**
     * Returns where the last render line of the quote ends.<br>
     * The whole render line counts and not only the last fragment of the quote, because other fragments of the line can be taller.
     */
    static float getBottom(@NotNull MarkdownQuoteContext context) {
        MarkdownTextFragment end = context.getEnd();
        float lastLineHeight = (end.line != null) ? end.line.lineHeight : end.getRenderHeight();
        return getLineY(end) + lastLineHeight;
    }

    /**
     * Returns where the render line of the fragment starts. The line can be outside of the visible range, where fragments don't get a new position when the text moves.
     */
    private static float getLineY(@NotNull MarkdownTextFragment fragment) {
        return (fragment.line != null) ? fragment.line.getRenderY() : fragment.y;
    }

    /**
     * Returns if the quote has a bar. A bar stands on the side the quote is aligned to, so centered quotes have none.
     */
    static boolean hasBar(@NotNull MarkdownQuoteContext context) {
        return context.getStart().alignment != MarkdownAlignment.CENTERED;
    }

    static float getBarWidth(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.sized(renderer.style.quoteBarWidth.get());
    }

    /**
     * Returns the X position of the bar of the quote.<br>
     * Inside the text area, the bar stands in the space the quote indent keeps free next to the text. It must not reach into the padding
     * of the renderer unless the style asks for that, because containers like scroll areas clip their content there.
     */
    static float getBarX(@NotNull MarkdownQuoteContext context) {
        MarkdownRenderer renderer = context.getStart().renderer;
        float barWidth = getBarWidth(renderer);
        boolean inside = (renderer.style.quoteBarPosition.get() == MarkdownQuoteBarPosition.INSIDE);
        if (context.getStart().alignment == MarkdownAlignment.RIGHT) {
            float textAreaRight = renderer.x + renderer.getMeasuredWidth() - renderer.scaling.padding();
            return inside ? (textAreaRight - barWidth) : textAreaRight;
        }
        float textAreaLeft = renderer.x + renderer.scaling.padding();
        return inside ? textAreaLeft : (textAreaLeft - barWidth);
    }

}
