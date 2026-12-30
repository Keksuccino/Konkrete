package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.LineStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.TextShadow;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.layout.ElementBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.LineBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.TextFragment;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Draws the lines below, above and through the text of an element. CSS leaves their exact places and sizes to the browser, so there are no official ones. These here look like in common browsers.
 */
final class DecorationPainter {

    /** The thickness of a line relative to the size of the font. */
    private static final double THICKNESS = 0.1;

    private final MaskPainter masks;
    private CuePlace place;
    private CuePicture picture;

    DecorationPainter(@NotNull MaskPainter masks) {
        this.masks = masks;
    }

    /**
     * Starts with a new cue. The {@link MaskPainter} has to know it already.
     */
    void begin(@NotNull CuePlace place, @NotNull CuePicture picture) {
        this.place = place;
        this.picture = picture;
    }

    /**
     * Draws one of the lines that an element can have, with its shadows.
     *
     * @param kind One of the bits of {@link CueStyle#decorationLines}.
     * @param fragments The text of the same line, for the gaps where letters cross it.
     */
    void paint(@NotNull ElementBox box, @NotNull CueStyle style, int kind, @NotNull List<TextFragment> fragments) {
        double size = this.place.box().getFont(box.element()).size();
        double thickness = Math.max(1.0, Double.isNaN(style.decorationThickness) ? (size * THICKNESS) : style.decorationThickness);
        double top = this.findTop(box, kind, size, thickness);
        int[] tops = {(int) Math.round(top)};
        if (style.decorationStyle == LineStyle.DOUBLE) {
            // The other line is farther away from the text
            int other = (int) Math.round((kind == CueStyle.OVERLINE) ? (top - thickness - 1.0) : (top + thickness + 1.0));
            tops = new int[] {Math.min(tops[0], other), Math.max(tops[0], other)};
        }
        this.paintLines(box, style, tops, thickness, (kind == CueStyle.LINE_THROUGH) ? List.of() : fragments);
    }

    /**
     * Where the upper edge of a line is, relative to the line of text.
     */
    private double findTop(@NotNull ElementBox box, int kind, double size, double thickness) {
        int ascent = this.place.box().getFont(box.element()).getAscent();
        if (kind == CueStyle.OVERLINE) return box.fontTop() - Math.floor(thickness);
        if (kind == CueStyle.LINE_THROUGH) return box.fontTop() + ((2.0 * ascent) / 3.0) - (thickness / 2.0);
        if (!this.place.box().isVertical()) return box.fontTop() + ascent + Math.ceil(thickness / 2.0);
        // Upright characters have no baseline, so it's directly below the square around them
        int fontHeight = ascent + this.place.box().getFont(box.element()).getDescent();
        return Math.floor(box.fontTop() + (fontHeight / 2.0) + (size / 2.0) + 1.0);
    }

    /**
     * @param tops Where the upper edge of every line is. If there are two, both get the same gaps.
     */
    private void paintLines(@NotNull ElementBox box, @NotNull CueStyle style, int @NotNull [] tops, double thickness, @NotNull List<TextFragment> fragments) {
        boolean vertical = this.place.box().isVertical();
        double origin = vertical ? this.place.y() : this.place.x();
        int padding = this.masks.getArea().padding();
        double visibleStart = -padding - origin;
        double visibleEnd = (vertical ? this.masks.getArea().height() : this.masks.getArea().width()) + padding - origin;
        LineStyle lineStyle = (style.decorationStyle == LineStyle.DOUBLE) ? LineStyle.SOLID : style.decorationStyle;
        // Straight lines are only sharp if they have whole pixels
        boolean straight = (lineStyle == LineStyle.SOLID) || (lineStyle == LineStyle.DASHED);
        int height = (int) thickness;
        if (straight) thickness = height;
        List<double[]> parts = LinePattern.split(lineStyle, Math.round(box.left()), Math.round(box.right()), thickness, visibleStart, visibleEnd);
        if (parts.isEmpty()) return;
        parts = this.addGaps(parts, !straight, box, tops[0], tops[tops.length - 1] + height, height, fragments);
        if (parts.isEmpty()) return;
        for (int i = style.shadows.size() - 1; i >= 0; i--) {
            for (int top : tops) this.paintShadow(box.line(), parts, top, thickness, lineStyle, style.shadows.get(i), style.color);
        }
        int color = style.decorationColor.resolve(style.color);
        for (int top : tops) this.paintLine(box.line(), parts, top, thickness, lineStyle, color);
    }

    /**
     * Waves are around their middle, and they start one thickness lower because they go up too.
     */
    private static double getShapeTop(int top, double thickness, @NotNull LineStyle style) {
        return (style == LineStyle.WAVY) ? (top + thickness) : top;
    }

    private void paintShadow(@NotNull LineBox line, @NotNull List<double[]> parts, int top, double thickness, @NotNull LineStyle style, @NotNull TextShadow shadow, int textColor) {
        int color = shadow.color().resolve(textColor);
        if ((color >>> 24) == 0) return;
        PlacedMasks masks = this.masks.paintLine(line, parts, getShapeTop(top, thickness, style), thickness, style, shadow);
        if (masks != null) this.picture.addMask(masks, masks.masks().shadow, color);
    }

    private void paintLine(@NotNull LineBox line, @NotNull List<double[]> parts, int top, double thickness, @NotNull LineStyle style, int color) {
        if ((color >>> 24) == 0) return;
        if ((style == LineStyle.SOLID) || (style == LineStyle.DASHED)) {
            for (double[] part : parts) {
                int[] rectangle = this.place.getRectangle(line, part[0], part[1], top, top + (int) thickness);
                this.picture.addRectangle(rectangle[0], rectangle[1], rectangle[2], rectangle[3], color);
            }
            return;
        }
        PlacedMasks masks = this.masks.paintLine(line, parts, getShapeTop(top, thickness, style), thickness, style, null);
        if (masks != null) this.picture.addMask(masks, (style == LineStyle.WAVY) ? masks.masks().border : masks.masks().text, color);
    }

    /**
     * Interrupts a line where letters like g and y cross it ({@code text-decoration-skip-ink}).
     *
     * @param complete If a part disappears completely when a letter crosses it. Otherwise, only a piece of it is missing.
     * @param top Everything between the top and the bottom counts as crossed.
     * @param space How far the line stays away from the letter.
     */
    @NotNull
    private List<double[]> addGaps(@NotNull List<double[]> parts, boolean complete, @NotNull ElementBox box, int top, int bottom, int space, @NotNull List<TextFragment> fragments) {
        int offset = (int) Math.floor(parts.get(0)[0]) - 1;
        int length = (int) Math.ceil(parts.get(parts.size() - 1)[1]) + 1 - offset;
        BitSet covered = new BitSet();
        for (TextFragment fragment : fragments) {
            if (!fragment.ideographic() && isInside(fragment.node(), box.element())) this.findCrossings(fragment, top, bottom, space, offset, length, covered);
        }
        if (covered.isEmpty()) return parts;
        List<double[]> result = new ArrayList<>();
        for (double[] part : parts) {
            int start = (int) Math.round(part[0]) - offset;
            int end = (int) Math.round(part[1]) - offset;
            int crossing = covered.nextSetBit(start);
            if ((crossing < 0) || (crossing >= end)) {
                result.add(part);
            } else if (!complete) {
                for (int position = covered.nextClearBit(start); position < end; ) {
                    crossing = covered.nextSetBit(position);
                    int stop = ((crossing < 0) || (crossing > end)) ? end : crossing;
                    result.add(new double[] {position + offset, stop + offset});
                    position = covered.nextClearBit(stop);
                    if (stop == end) break;
                }
            }
        }
        return result;
    }

    private static boolean isInside(@NotNull CueNode node, @NotNull CueNode element) {
        CueNode parent = node.getParent();
        while ((parent != null) && (parent != element)) parent = parent.getParent();
        return parent != null;
    }

    /**
     * Marks all positions along the line where a text crosses it, and some space next to them.
     *
     * @param offset The position that the first bit stands for.
     */
    private void findCrossings(@NotNull TextFragment fragment, int top, int bottom, int space, int offset, int length, @NotNull BitSet covered) {
        PlacedMasks masks = this.masks.paintText(fragment, 0.0, true);
        SegmentMasks.Layer text = (masks != null) ? masks.masks().text : null;
        if (text == null) return;
        boolean vertical = this.place.box().isVertical();
        int[] rectangle = this.place.getRectangle(fragment.line(), offset, offset + length, top, bottom);
        Mask mask = text.mask();
        int maskX = masks.x() + text.x();
        int maskY = masks.y() + text.y();
        int left = Math.max(rectangle[0], maskX + mask.getX());
        int upper = Math.max(rectangle[1], maskY + mask.getY());
        int right = Math.min(rectangle[2], maskX + mask.getX() + mask.getWidth());
        int lower = Math.min(rectangle[3], maskY + mask.getY() + mask.getHeight());
        for (int y = upper; y < lower; y++) {
            for (int x = left; x < right; x++) {
                if (mask.get(x - maskX, y - maskY) == 0) continue;
                int position = vertical ? (y - rectangle[1]) : (x - rectangle[0]);
                covered.set(Math.max(0, position - space), position + space + 1);
            }
        }
    }

}
