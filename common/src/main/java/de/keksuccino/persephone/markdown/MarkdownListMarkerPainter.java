package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownMarkerAlignment;
import de.keksuccino.persephone.markdown.style.MarkdownMarkerShape;
import de.keksuccino.persephone.markdown.style.MarkdownNumberAlignment;
import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Measures and draws the markers in front of list items.<br>
 * A marker stands in a square area in front of the text of its item. Everything about it scales with that text.
 */
final class MarkdownListMarkerPainter {

    private MarkdownListMarkerPainter() {
    }

    /**
     * Returns how far the text of a list item gets indented, in pixels of text at its normal size.
     *
     * @param fragment Any fragment of the item.
     */
    static float getTextIndent(@NotNull MarkdownTextFragment fragment) {
        MarkdownStyle style = fragment.renderer.style;
        float indent = (style.listIndent.get() * fragment.listLevel) + style.listTextOffset.get();
        // Numbers are wider than markers
        if (fragment.listMarker == MarkdownListMarker.NUMBER) indent += style.listNumberIndent.get();
        return indent;
    }

    /**
     * Returns if the list item the fragment starts has the marker for removed things instead of the marker of its list level.
     */
    static boolean isRemovedItem(@NotNull MarkdownTextFragment fragment) {
        if ((fragment.listMarker != MarkdownListMarker.DASH) || (fragment.listLevel != 1)) return false;
        switch (fragment.renderer.style.listMinusMarkerMode.get()) {
            case ALWAYS:
                return true;
            case AUTOMATIC:
                return fragment.listHasPlusItems;
            default:
                return false;
        }
    }

    /**
     * Returns the shape of the marker of the list item the fragment starts. The character the item starts with decides,
     * and items that start with "-" have the marker of their list level unless they stand for removed things.
     */
    @NotNull
    static MarkdownMarkerShape getMarkerShape(@NotNull MarkdownTextFragment fragment) {
        MarkdownStyle style = fragment.renderer.style;
        switch (fragment.listMarker) {
            case PLUS:
                return style.listPlusMarkerShape.get();
            case TILDE:
                return style.listTildeMarkerShape.get();
            case ASTERISK:
                return style.listAsteriskMarkerShape.get();
            default:
                return isRemovedItem(fragment) ? style.listMinusMarkerShape.get() : style.listLevel(fragment.listLevel).markerShape.get();
        }
    }

    @NotNull
    static MarkdownStyleOption.ColorOption getMarkerColor(@NotNull MarkdownTextFragment fragment) {
        MarkdownStyle style = fragment.renderer.style;
        switch (fragment.listMarker) {
            case PLUS:
                return style.listPlusMarkerColor;
            case TILDE:
                return style.listTildeMarkerColor;
            case ASTERISK:
                return style.listAsteriskMarkerColor;
            default:
                return isRemovedItem(fragment) ? style.listMinusMarkerColor : style.listLevel(fragment.listLevel).markerColor;
        }
    }

    /**
     * Draws the marker of the list item that starts in the given line.
     */
    static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextLine line) {
        MarkdownRenderer renderer = line.renderer;
        MarkdownTextFragment first = line.fragments.getFirst();
        float scale = first.getScale();
        if (line.listNumber != null) {
            graphics.pose().pushMatrix();
            try {
                graphics.pose().translate(getNumberX(line), first.getTextY());
                graphics.pose().scale(scale, scale);
                renderer.textFont.draw(graphics, line.listNumber, 0.0F, 0.0F, renderer.getRenderColor(renderer.style.listNumberColor), renderer.textFont.hasShadow());
            } finally {
                graphics.pose().popMatrix();
            }
            return;
        }
        MarkdownPaint.marker(graphics, renderer, getMarkerShape(first), getMarkerX(first), getMarkerY(first), renderer.style.listMarkerSize.get() * scale, scale, renderer.textFont.metrics().capHeight() * scale, renderer.getRenderColor(getMarkerColor(first)));
    }

    /**
     * Gives the line the number of the numbered list item that starts in it, or none if no such item does.
     */
    static void prepareNumber(@NotNull MarkdownTextLine line) {
        MarkdownTextFragment first = line.fragments.isEmpty() ? null : line.fragments.getFirst();
        if ((first == null) || !first.listItemStart || (first.listMarker != MarkdownListMarker.NUMBER) || (first.listNumber == null)) {
            line.listNumber = null;
            return;
        }
        // The number shows the way it got typed
        line.listNumber = Component.literal(first.listNumber);
        line.listNumberWidth = line.renderer.textFont.width(first.listNumber);
    }

    /**
     * Returns the X position of the number of a numbered list item. With {@link MarkdownNumberAlignment#RIGHT}, all numbers end right in front of the text. Otherwise, they all start where the markers
     * of other items start. They still have more room, because the text of numbered items is further to the right.
     *
     * @param line A line that starts a numbered list item.
     */
    static float getNumberX(@NotNull MarkdownTextLine line) {
        MarkdownStyle style = line.renderer.style;
        MarkdownTextFragment first = line.fragments.getFirst();
        float scale = first.getScale();
        if (style.listNumberAlignment.get() == MarkdownNumberAlignment.RIGHT) {
            return first.getTextX() - ((style.listNumberGap.get() + line.listNumberWidth) * scale);
        }
        return first.getTextX() - ((style.listNumberIndent.get() + style.listMarkerGap.get() + style.listMarkerSize.get()) * scale);
    }

    /**
     * Returns the left edge of the square area for the marker of a list item. The area is always at the same distance in front of the text, no matter what else indents the text, like a quote around
     * the item.
     *
     * @param fragment The first fragment of the item.
     */
    static float getMarkerX(@NotNull MarkdownTextFragment fragment) {
        MarkdownStyle style = fragment.renderer.style;
        return fragment.getTextX() - ((style.listMarkerGap.get() + style.listMarkerSize.get()) * fragment.getScale());
    }

    static float getMarkerY(@NotNull MarkdownTextFragment fragment) {
        MarkdownRenderer renderer = fragment.renderer;
        float scale = fragment.getScale();
        float size = renderer.style.listMarkerSize.get() * scale;
        if (renderer.style.listMarkerAlignment.get() == MarkdownMarkerAlignment.LINE_CENTER) {
            return fragment.getTextY() + (fragment.getTextHeight() * 0.5F) - (size * 0.5F);
        }
        MarkdownFontMetrics metrics = renderer.textFont.metrics();
        return fragment.getTextY() + ((metrics.baseline() - (metrics.xHeight() * 0.5F)) * scale) - (size * 0.5F);
    }

}
