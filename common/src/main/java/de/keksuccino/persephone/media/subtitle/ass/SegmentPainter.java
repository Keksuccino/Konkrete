package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.glyph.DrawArea;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentFilter;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeOutline;
import de.keksuccino.persephone.media.subtitle.glyph.ShapePainter;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the masks of a segment: finds out how every glyph and its border look on the screen, and lets {@link ShapePainter} draw them.
 */
final class SegmentPainter {

    private final ShapePainter painter;
    private final GlyphProjection projection = new GlyphProjection();
    /** The matrix of a glyph on the screen, without the scale of its shape. */
    private final double[] glyphMatrix = new double[9];
    /** The same with the scale and the position of the shape. */
    private final double[] shapeMatrix = new double[9];
    /** The same for the box behind a glyph. */
    private final double[] boxMatrix = new double[9];

    SegmentPainter(@NotNull ShapePainter painter) {
        this.painter = painter;
    }

    /**
     * Fills the masks and the position of the target. Its filter has to be set already.
     *
     * @param area Nothing outside of it gets drawn.
     */
    void paint(@NotNull Segment segment, @NotNull ShapedLine line, @NotNull TextStyle style, @NotNull EventPlacement placement, @NotNull ScreenGeometry geometry, @NotNull EventScale scale, @NotNull DrawArea area, @NotNull PaintedSegment target) {
        target.hasMasks = true;
        target.masks = null;
        target.leftEdge = Integer.MAX_VALUE;
        // Nothing would be left of it
        if ((style.scaleX == 0.0) || (style.scaleY == 0.0)) return;
        SegmentFilter filter = target.filter;
        this.projection.setStyle(style, scale, geometry.aspect);
        double screenX = geometry.stretch(placement.textX);
        int screenY = (int) Math.rint(placement.textY * 64.0);
        // The shadow belongs to the text, so it moves the center of the rotation
        int offsetX = (int) Math.rint((((style.shadowX * scale.borderX()) / geometry.aspect) - placement.centerX) * 64.0);
        int offsetY = (int) Math.rint(((style.shadowY * scale.borderY()) - placement.centerY) * 64.0);
        boolean hasBoxes = filter.box && (filter.hasBorder || filter.hasShadow);
        this.painter.begin();
        for (int i = segment.firstVisible; i < segment.end; i++) {
            if (line.glyphs[i].hidden || (line.glyphs[i].character == '\n')) continue;
            for (Glyph glyph = line.glyphs[i]; glyph != null; glyph = glyph.next) {
                double x = Math.rint((screenX + ((glyph.x / 64.0) * geometry.aspect)) * 64.0);
                this.projection.project(glyph.x + offsetX, glyph.y + offsetY, glyph.ascent, x, screenY + glyph.y, this.glyphMatrix);
                scaleMatrix(this.glyphMatrix, glyph.scaleX, glyph.scaleY, 0.0, glyph.shapeY, this.shapeMatrix);
                if (segment.karaoke == KaraokeType.FILL) target.leftEdge = Math.min(target.leftEdge, findLeftEdge(glyph.shape, this.shapeMatrix));
                if (hasBoxes) {
                    this.setBoxMatrix(glyph, style, geometry, scale);
                    this.painter.addWithBox(glyph.shape, this.shapeMatrix, this.boxMatrix, area);
                } else if (filter.hasBorder && !filter.box) {
                    // The border belongs to the shape before it gets scaled and rotated, so its size has to be the other way around
                    double borderX = (64.0 * scale.borderX() * style.borderX) / glyph.scaleX / geometry.aspect;
                    double borderY = (64.0 * scale.borderY() * style.borderY) / glyph.scaleY;
                    this.painter.addWithBorder(glyph.shape, this.shapeMatrix, borderX, borderY, area);
                } else {
                    this.painter.add(glyph.shape, this.shapeMatrix, area);
                }
            }
        }
        target.masks = this.painter.finish(filter, area);
        if (target.masks == null) return;
        target.x = this.painter.getX();
        target.y = this.painter.getY();
    }

    /**
     * Adds a scale and a movement that happen before the rest of a matrix.
     */
    private static void scaleMatrix(double @NotNull [] matrix, double scaleX, double scaleY, double x, double y, double @NotNull [] target) {
        for (int row = 0; row < 9; row += 3) {
            target[row] = matrix[row] * scaleX;
            target[row + 1] = matrix[row + 1] * scaleY;
            target[row + 2] = (matrix[row] * x) + (matrix[row + 1] * y) + matrix[row + 2];
        }
    }

    /**
     * The leftmost control point on the screen in 1/64 pixels.
     */
    private static int findLeftEdge(@NotNull ShapeOutline shape, double @NotNull [] matrix) {
        Outline outline = shape.outline;
        double min = Integer.MAX_VALUE;
        for (int i = 0; i < outline.getPointCount(); i++) {
            double x = outline.getX(i) * shape.unit;
            double y = outline.getY(i) * shape.unit;
            double depth = Math.max(0.1, (matrix[6] * x) + (matrix[7] * y) + matrix[8]);
            min = Math.min(min, ((matrix[0] * x) + (matrix[1] * y) + matrix[2]) / depth);
        }
        return (int) Math.rint(min);
    }

    /**
     * Finds the place of the box behind a glyph for border style 3.
     */
    private void setBoxMatrix(@NotNull Glyph glyph, @NotNull TextStyle style, @NotNull ScreenGeometry geometry, @NotNull EventScale scale) {
        // The scale of the text counts twice here. That's a mistake of the first renderer of this format, but scripts got made with it.
        double borderX = Math.max(64.0, ((64.0 * style.borderX * scale.borderX()) / geometry.aspect) * style.scaleX);
        double borderY = Math.max(64.0, (64.0 * style.borderY * scale.borderY()) * style.scaleY);
        int spacing = (glyph.font != null) ? LineLayout.getSpacing(style, scale, geometry.aspect) : 0;
        double width = (spacing + glyph.advance) * style.scaleX;
        double height = (glyph.ascent + glyph.descent) * style.scaleY;
        scaleMatrix(this.glyphMatrix, (width + (2.0 * borderX)) / 64.0, (height + (2.0 * borderY)) / 64.0, -borderX, -borderY - glyph.ascent, this.boxMatrix);
    }

}
