package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.Glyph.LineBreak;
import de.keksuccino.persephone.media.subtitle.ass.script.AssDrawing;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.shape.BidiText;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Gives all glyphs of an event their size and their position relative to the text, whose origin is the left end of the baseline of the first line. Doesn't know where the text is on the screen. Gets reused.<br><br>
 *
 * Positions are calculated in whole 1/64 pixels, step by step in the same way for every text. Rounding at other places would make lines a bit longer or shorter than what the authors of scripts have seen.
 */
final class LineLayout {

    /** The fixed size of the shaper in pixels. */
    private static final double SHAPED_SIZE = 256.0;

    private final ShapeCache shapes;
    private final LineBreaker breaker = new LineBreaker();
    /** The visual order of the characters, if it's not the logical one. */
    private int[] order = {};
    private byte[] levels = {};
    /** Height above and below the baseline of every line in pixels. */
    private double[] ascents = new double[4];
    private double[] descents = new double[4];
    private int lineCount;

    Segment[] segments = {};
    int segmentCount;
    /** The box of the text in pixels, without borders. */
    double left;
    double top;
    double right;
    double bottom;
    /** How much space the borders need around the text in whole pixels. */
    int borderSide;
    int borderTop;
    int borderBottom;

    LineLayout(@NotNull ShapeCache shapes) {
        this.shapes = shapes;
    }

    /**
     * Calculates everything.
     *
     * @param aspect See {@link ScreenGeometry#aspect}. The result is without it, so everything horizontal still has to get multiplied with it.
     * @param maxWidth In pixels, also without the aspect. Longer lines get wrapped if the wrap style allows it.
     * @param wrapStyle See {@link de.keksuccino.persephone.media.subtitle.ass.script.AssLine#getWrapStyle()}.
     * @param unicodeWrapping If lines can also get wrapped in the middle of text without spaces, like Chinese and Japanese. Otherwise only after spaces.
     * @param scrolls If the text moves horizontally over the screen. Then its lines only get aligned to each other, and not to the screen.
     */
    void layout(@NotNull ShapedLine line, @NotNull EventState state, @NotNull EventScale scale, double aspect, double maxWidth, int wrapStyle, boolean unicodeWrapping, boolean scrolls) {
        this.measureGlyphs(line, state, scale, aspect);
        placeInOneLine(line);
        this.breaker.breakLines(line, maxWidth, wrapStyle, unicodeWrapping);
        this.measureLines(line, state, scale);
        this.findSegments(line);
        this.placeInVisualOrder(line);
        this.align(line, state.alignment, maxWidth, scrolls);
        this.findBox(line);
        this.shear(line, state);
    }

    private void measureGlyphs(@NotNull ShapedLine line, @NotNull EventState state, @NotNull EventScale scale, double aspect) {
        for (int i = 0; i < line.length; i++) {
            Glyph glyph = line.glyphs[i];
            TextRun run = state.runs[glyph.run];
            glyph.hidden = glyph.unused;
            glyph.trimmed = false;
            glyph.lineBreak = LineBreak.NONE;
            glyph.startsSegment = run.startsSegment && (run.start == i);
            if (run.drawing != null) {
                this.measureDrawing(glyph, run.drawing, run.style, scale, aspect);
            } else {
                this.measureText(glyph, run.style, scale, aspect);
            }
            if ((i > 0) && !run.style.italic && state.runs[line.glyphs[i - 1].run].style.italic) makeRoomForItalic(line, state, i - 1);
            if (run.drawing == null) glyph.fullAdvance += getSpacing(run.style, scale, aspect);
        }
    }

    /**
     * Additional space after every character of a text, in 1/64 pixels.
     */
    static int getSpacing(@NotNull TextStyle style, @NotNull EventScale scale, double aspect) {
        return (int) Math.rint(((style.spacing * scale.spacing()) / aspect) * style.scaleX * 64.0);
    }

    private void measureText(@NotNull Glyph first, @NotNull TextStyle style, @NotNull EventScale scale, double aspect) {
        OpenTypeFont font = first.font.font();
        // The height decides about the size in both directions
        double size = Math.abs(style.fontSize * scale.y()) / SHAPED_SIZE;
        double scaleX = style.scaleX * size;
        double scaleY = style.scaleY * size;
        // OpenTypeFont.scale would be a tiny bit too inexact here, it rounds like the shaper needs it
        double shapedScale = ShapeCache.getScale(font);
        int ascent = (int) Math.rint(Math.rint(font.getAscent() * shapedScale) * scaleY);
        int descent = (int) Math.rint(Math.rint(font.getDescent() * shapedScale) * scaleY);
        first.fullAdvance = 0;
        for (Glyph glyph = first; glyph != null; glyph = glyph.next) {
            glyph.shape = this.shapes.getGlyph(glyph.font, glyph.id, glyph.rotated, style.underline, style.strikeout);
            glyph.scaleX = scaleX;
            glyph.scaleY = scaleY;
            glyph.shapeY = 0.0;
            glyph.advance = (int) Math.rint(glyph.shapedAdvance * scaleX);
            glyph.offsetX = (int) Math.rint(glyph.shapedOffsetX * scaleX);
            glyph.offsetY = (int) Math.rint(glyph.shapedOffsetY * scaleY);
            glyph.left = (int) Math.rint(glyph.shape.left * scaleX);
            glyph.right = (int) Math.rint(glyph.shape.right * scaleX);
            glyph.ascent = ascent;
            glyph.descent = descent;
            first.fullAdvance += glyph.advance;
        }
    }

    private void measureDrawing(@NotNull Glyph glyph, @NotNull AssDrawing drawing, @NotNull TextStyle style, @NotNull EventScale scale, double aspect) {
        double scaleX = style.scaleX * drawing.scale() * scale.x() / aspect;
        double scaleY = style.scaleY * drawing.scale() * scale.y();
        double descent = drawing.baselineOffset() * 64.0;
        double ascent = (drawing.shape().height() * 64.0) - descent;
        glyph.shape = this.shapes.getDrawing(drawing.shape(), drawing.shape().outline());
        glyph.scaleX = scaleX;
        glyph.scaleY = scaleY;
        glyph.shapeY = -ascent * scaleY;
        glyph.advance = (int) Math.rint(drawing.shape().width() * 64.0 * scaleX);
        glyph.fullAdvance = glyph.advance;
        glyph.offsetX = 0;
        glyph.offsetY = 0;
        glyph.left = (int) Math.rint(glyph.shape.left * scaleX);
        glyph.right = (int) Math.rint(glyph.shape.right * scaleX);
        glyph.ascent = (int) Math.rint(ascent * scaleY);
        glyph.descent = (int) Math.rint(descent * scaleY);
    }

    /**
     * Italic letters reach over their advance at the top, so they would touch upright text behind them.
     */
    private static void makeRoomForItalic(@NotNull ShapedLine line, @NotNull EventState state, int index) {
        Glyph glyph = line.glyphs[index];
        while ((index > 0) && (glyph.right == glyph.left) && state.runs[glyph.run].style.italic) glyph = line.glyphs[--index];
        glyph.fullAdvance = Math.max(glyph.fullAdvance, glyph.right);
    }

    /**
     * Places all characters next to each other, as if there were no lines.
     */
    private static void placeInOneLine(@NotNull ShapedLine line) {
        int x = 0;
        for (int i = 0; i < line.length; i++) {
            Glyph glyph = line.glyphs[i];
            glyph.x = x;
            x += glyph.fullAdvance;
        }
    }

    /**
     * Finds the height of all lines, which is the one of their largest glyphs. Spaces at the start and the end only count if there is nothing else, and empty lines only have half of their height.
     */
    private void measureLines(@NotNull ShapedLine line, @NotNull EventState state, @NotNull EventScale scale) {
        this.lineCount = 0;
        this.borderSide = 0;
        double height = 0.0;
        int start = 0;
        for (int end = 1; end <= line.length; end++) {
            if ((end < line.length) && (line.glyphs[end].lineBreak == LineBreak.NONE)) continue;
            height += this.measureLine(line, state, scale, start, end);
            start = end;
        }
        this.top = -this.ascents[0];
        this.bottom = this.top + height;
    }

    /**
     * @return The height of the line in pixels.
     */
    private double measureLine(@NotNull ShapedLine line, @NotNull EventState state, @NotNull EventScale scale, int start, int end) {
        int ascent = 0;
        int descent = 0;
        double borderX = 0.0;
        double borderY = 0.0;
        boolean onlyBreaks = true;
        boolean onlyTrimmed = true;
        for (int i = start; i < end; i++) {
            Glyph glyph = line.glyphs[i];
            if (onlyTrimmed && !glyph.trimmed) {
                onlyTrimmed = false;
                ascent = 0;
                descent = 0;
                borderX = 0.0;
                borderY = 0.0;
            } else if (!onlyTrimmed && glyph.trimmed) {
                continue;
            }
            TextStyle style = state.runs[glyph.run].style;
            ascent = Math.max(ascent, glyph.ascent);
            descent = Math.max(descent, glyph.descent);
            borderX = Math.max(borderX, style.borderX);
            borderY = Math.max(borderY, style.borderY);
            if (glyph.character != '\n') onlyBreaks = false;
        }
        if (this.lineCount == this.ascents.length) {
            this.ascents = Arrays.copyOf(this.ascents, this.lineCount * 2);
            this.descents = Arrays.copyOf(this.descents, this.lineCount * 2);
        }
        double unit = onlyBreaks ? (0.5 / 64.0) : (1.0 / 64.0);
        this.ascents[this.lineCount] = unit * ascent;
        this.descents[this.lineCount] = unit * descent;
        this.borderBottom = (int) ((scale.borderY() * borderY) + 0.5);
        if (this.lineCount == 0) this.borderTop = this.borderBottom;
        this.borderSide = Math.max(this.borderSide, (int) ((scale.borderX() * borderX) + 0.5));
        this.lineCount++;
        return (unit * ascent) + (unit * descent);
    }

    /**
     * Has to happen while the positions still are the ones from {@link #placeInOneLine}, because the time of karaoke goes in the direction of the text, not in the one on the screen.
     */
    private void findSegments(@NotNull ShapedLine line) {
        this.segmentCount = 0;
        int start = 0;
        for (int end = 1; end <= line.length; end++) {
            if ((end < line.length) && !line.glyphs[end].startsSegment) continue;
            Segment segment = this.addSegment();
            segment.start = start;
            segment.end = end;
            int first = start;
            while ((first < (end - 1)) && line.glyphs[first].hidden) first++;
            int last = end - 1;
            while ((last > first) && line.glyphs[last].hidden) last--;
            segment.firstVisible = line.glyphs[first].hidden ? -1 : first;
            segment.fillStart = line.glyphs[first].x;
            segment.fillEnd = line.glyphs[last].x + line.glyphs[last].advance;
            start = end;
        }
    }

    @NotNull
    private Segment addSegment() {
        if (this.segmentCount == this.segments.length) {
            this.segments = Arrays.copyOf(this.segments, Math.max(4, this.segmentCount * 2));
            for (int i = this.segmentCount; i < this.segments.length; i++) this.segments[i] = new Segment();
        }
        return this.segments[this.segmentCount++];
    }

    private void placeInVisualOrder(@NotNull ShapedLine line) {
        if (line.rightToLeft) this.findVisualOrder(line);
        int x = 0;
        int y = 0;
        int lineNumber = 0;
        for (int i = 0; i < line.length; i++) {
            if (line.glyphs[i].lineBreak != LineBreak.NONE) {
                x = 0;
                y += (int) Math.rint(this.descents[lineNumber] * 64.0);
                y += (int) Math.rint(this.ascents[++lineNumber] * 64.0);
            }
            Glyph first = this.getVisualGlyph(line, i);
            if (first.hidden) continue;
            int glyphX = x;
            for (Glyph glyph = first; glyph != null; glyph = glyph.next) {
                glyph.x = glyphX + glyph.offsetX;
                glyph.y = y + glyph.offsetY;
                glyphX += glyph.advance;
            }
            x += first.fullAdvance;
        }
    }

    /**
     * Every line of every paragraph gets ordered on its own.
     */
    private void findVisualOrder(@NotNull ShapedLine line) {
        if (this.order.length < line.length) {
            this.order = new int[line.length];
            this.levels = new byte[line.length];
        }
        // Ordering changes the levels, but they are needed again when the text gets a new layout
        System.arraycopy(line.levels, 0, this.levels, 0, line.length);
        int start = 0;
        for (int end = 1; end <= line.length; end++) {
            if ((end < line.length) && !line.paragraphEnds[end - 1] && (line.glyphs[end].lineBreak == LineBreak.NONE)) continue;
            BidiText.reorder(line.characters, start, end, line.paragraphLevels[end - 1], this.levels, this.order);
            start = end;
        }
    }

    @NotNull
    private Glyph getVisualGlyph(@NotNull ShapedLine line, int position) {
        return line.glyphs[line.rightToLeft ? this.order[position] : position];
    }

    private void align(@NotNull ShapedLine line, int alignment, double maxWidth, boolean scrolls) {
        int column = (alignment - 1) % 3;
        if ((column == 0) && !scrolls) return;
        double space = scrolls ? this.getMaxLineWidth(line) : maxWidth;
        int start = 0;
        double width = 0.0;
        for (int end = 0; end <= line.length; end++) {
            if ((end > start) && ((end == line.length) || (line.glyphs[end].lineBreak != LineBreak.NONE))) {
                int shift = (int) Math.rint(((column == 0) ? 0.0 : ((column == 1) ? ((space - width) / 2.0) : (space - width))) * 64.0);
                for (int i = start; i < end; i++) {
                    for (Glyph glyph = line.glyphs[i]; glyph != null; glyph = glyph.next) glyph.x += shift;
                }
                start = end;
                width = 0.0;
            }
            if (end < line.length) width += getVisibleWidth(line.glyphs[end]);
        }
    }

    private double getMaxLineWidth(@NotNull ShapedLine line) {
        double max = 0.0;
        double width = 0.0;
        for (int i = 0; i < line.length; i++) {
            if (line.glyphs[i].lineBreak != LineBreak.NONE) width = 0.0;
            width += getVisibleWidth(line.glyphs[i]);
            max = Math.max(max, width);
        }
        return max;
    }

    private static double getVisibleWidth(@NotNull Glyph glyph) {
        return (glyph.hidden || (glyph.character == '\n')) ? 0.0 : (glyph.fullAdvance / 64.0);
    }

    private void findBox(@NotNull ShapedLine line) {
        this.left = 32000.0;
        this.right = -32000.0;
        for (int i = 0; i < line.length; i++) {
            Glyph glyph = line.glyphs[i];
            if (glyph.hidden) continue;
            double x = glyph.x / 64.0;
            this.left = Math.min(this.left, x);
            this.right = Math.max(this.right, x + (glyph.fullAdvance / 64.0));
        }
    }

    /**
     * Moves glyphs up or down for {@code \fay}. The shearing continues from glyph to glyph inside of a segment, or of a line if its direction is automatic.
     */
    private void shear(@NotNull ShapedLine line, @NotNull EventState state) {
        boolean wholeText = state.encoding == LineShaper.AUTOMATIC_DIRECTION;
        int y = 0;
        for (int i = 0; i < line.length; i++) {
            if ((line.glyphs[i].lineBreak != LineBreak.NONE) || (line.glyphs[i].startsSegment && !wholeText)) y = 0;
            Glyph first = this.getVisualGlyph(line, i);
            TextStyle style = state.runs[first.run].style;
            if ((style.scaleX == 0.0) || (style.scaleY == 0.0)) first.hidden = true;
            if (first.hidden || (style.shearY == 0.0)) continue;
            double shear = (style.shearY / style.scaleX) * style.scaleY;
            for (Glyph glyph = first; glyph != null; glyph = glyph.next) {
                glyph.y = (int) (glyph.y + y + (shear * glyph.offsetX));
                y = (int) (y + (shear * glyph.advance));
            }
        }
    }

}
