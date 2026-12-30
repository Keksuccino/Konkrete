package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.LineStyle;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws the property {@code outline}: a line around everything that belongs to an element. If the element has several lines of text, the outline goes around the shape that all of them have together, and not around each of them.<br><br>
 *
 * It works with horizontal stripes, in which no rectangle starts or ends. In each of them, the outline is everywhere where one of the rectangles would be if it were larger by the outline, but not where the ones without it are.
 */
final class OutlinePainter {

    /** The time grows with the square of it. There can't be more lines of text on a normal screen. */
    private static final int MAX_RECTANGLES = 1000;

    private OutlinePainter() {
    }

    /**
     * If an element has an outline.
     */
    static boolean hasOutline(@NotNull CueStyle style) {
        return (style.outlineStyle != LineStyle.NONE) && (style.outlineWidth > 0.0) && style.visible && ((style.outlineColor.resolve(style.color) >>> 24) != 0);
    }

    /**
     * @param rectangles Left, top, right and bottom of all areas of the element, in pixels of the canvas.
     * @param padding How far outside of the canvas something still has to get drawn.
     */
    static void paint(@NotNull List<int[]> rectangles, @NotNull CueStyle style, int width, int height, int padding, @NotNull CuePicture picture) {
        int color = style.outlineColor.resolve(style.color);
        int thickness = Math.max(1, (int) Math.min(style.outlineWidth, 1 << 20));
        int offset = (int) Math.round(Math.max(-(1 << 20), Math.min(style.outlineOffset, 1 << 20)));
        int[] visible = {-padding, -padding, width + padding, height + padding};
        List<int[]> near = new ArrayList<>();
        for (int[] rectangle : rectangles) {
            int[] outer = grow(rectangle, offset + thickness);
            if ((outer[0] < visible[2]) && (outer[2] > visible[0]) && (outer[1] < visible[3]) && (outer[3] > visible[1]) && (near.size() < MAX_RECTANGLES)) near.add(rectangle);
        }
        if (style.outlineStyle == LineStyle.DOUBLE && (thickness >= 3)) {
            int part = (thickness + 1) / 3;
            paintRing(near, offset, offset + part, LineStyle.SOLID, visible, color, picture);
            paintRing(near, offset + thickness - part, offset + thickness, LineStyle.SOLID, visible, color, picture);
        } else {
            paintRing(near, offset, offset + thickness, style.outlineStyle, visible, color, picture);
        }
    }

    /**
     * A negative number can't make it smaller than nothing.
     */
    private static int @NotNull [] grow(int @NotNull [] rectangle, int distance) {
        int horizontal = Math.max(distance, -((rectangle[2] - rectangle[0]) / 2));
        int vertical = Math.max(distance, -((rectangle[3] - rectangle[1]) / 2));
        return new int[] {rectangle[0] - horizontal, rectangle[1] - vertical, rectangle[2] + horizontal, rectangle[3] + vertical};
    }

    /**
     * Draws everything between two distances from the rectangles.
     */
    private static void paintRing(@NotNull List<int[]> rectangles, int inner, int outer, @NotNull LineStyle style, int @NotNull [] visible, int color, @NotNull CuePicture picture) {
        List<int[]> inside = new ArrayList<>(rectangles.size());
        List<int[]> outside = new ArrayList<>(rectangles.size());
        int[] rows = new int[rectangles.size() * 4];
        int rowCount = 0;
        for (int[] rectangle : rectangles) {
            int[] small = grow(rectangle, inner);
            int[] large = grow(rectangle, outer);
            inside.add(small);
            outside.add(large);
            for (int row : new int[] {small[1], small[3], large[1], large[3]}) rows[rowCount++] = Math.max(visible[1], Math.min(row, visible[3]));
        }
        Arrays.sort(rows);
        // Everything that the last stripe had, with the row where it started. It gets drawn as soon as it ends.
        List<int[]> open = new ArrayList<>();
        for (int i = 0; i < (rowCount - 1); i++) {
            int top = rows[i];
            if (top == rows[i + 1]) continue;
            List<int[]> spans = subtract(findSpans(outside, top), findSpans(inside, top));
            List<int[]> next = new ArrayList<>(spans.size());
            for (int[] span : spans) {
                int start = top;
                for (int j = 0; j < open.size(); j++) {
                    int[] before = open.get(j);
                    if ((before[0] != span[0]) || (before[2] != span[1])) continue;
                    start = before[1];
                    open.remove(j);
                    break;
                }
                next.add(new int[] {span[0], start, span[1], 0});
            }
            for (int[] finished : open) paintPart(finished[0], finished[1], finished[2], top, style, outer - inner, visible, color, picture);
            open = next;
        }
        for (int[] finished : open) paintPart(finished[0], finished[1], finished[2], rows[rowCount - 1], style, outer - inner, visible, color, picture);
    }

    /**
     * Finds the start and the end of everything that the rectangles cover in a row. The parts are sorted and don't touch each other.
     */
    @NotNull
    private static List<int[]> findSpans(@NotNull List<int[]> rectangles, int row) {
        List<int[]> spans = new ArrayList<>(2);
        for (int[] rectangle : rectangles) {
            if ((rectangle[1] <= row) && (rectangle[3] > row) && (rectangle[0] < rectangle[2])) spans.add(new int[] {rectangle[0], rectangle[2]});
        }
        if (spans.size() < 2) return spans;
        spans.sort((first, second) -> Integer.compare(first[0], second[0]));
        List<int[]> merged = new ArrayList<>(2);
        int[] last = null;
        for (int[] span : spans) {
            if ((last != null) && (span[0] <= last[1])) {
                last[1] = Math.max(last[1], span[1]);
            } else {
                last = span;
                merged.add(span);
            }
        }
        return merged;
    }

    @NotNull
    private static List<int[]> subtract(@NotNull List<int[]> spans, @NotNull List<int[]> holes) {
        if (holes.isEmpty()) return spans;
        List<int[]> result = new ArrayList<>(spans.size() + holes.size());
        for (int[] span : spans) {
            int start = span[0];
            for (int[] hole : holes) {
                if ((hole[1] <= start) || (hole[0] >= span[1])) continue;
                if (hole[0] > start) result.add(new int[] {start, hole[0]});
                start = hole[1];
            }
            if (start < span[1]) result.add(new int[] {start, span[1]});
        }
        return result;
    }

    /**
     * Draws a rectangle of the outline. Its longer side is the direction of the dots and dashes.
     */
    private static void paintPart(int left, int top, int right, int bottom, @NotNull LineStyle style, int thickness, int @NotNull [] visible, int color, @NotNull CuePicture picture) {
        boolean horizontal = (right - left) >= (bottom - top);
        int start = horizontal ? left : top;
        int end = horizontal ? right : bottom;
        for (double[] part : LinePattern.split(style, start, end, thickness, visible[horizontal ? 0 : 1], visible[horizontal ? 2 : 3])) {
            int partStart = (int) Math.round(part[0]);
            int partEnd = (int) Math.round(part[1]);
            picture.addRectangle(horizontal ? partStart : left, horizontal ? top : partStart, horizontal ? partEnd : right, horizontal ? bottom : partEnd, color);
        }
    }

}
