package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.ShapeCache.Border;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import de.keksuccino.persephone.media.subtitle.raster.OutlineStroker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Makes the masks of a segment: finds out how every glyph and its border look on the screen, gets their masks and combines them.
 */
final class SegmentPainter {

    /** The closest point of a shape counts as at most this much larger than its center, like in {@link MaskTransform}. */
    private static final double MAX_DEPTH_RATIO = 16.0;
    /** The error of a border on the screen in 1/64 pixels. */
    private static final double BORDER_ERROR = 8.0;
    private static final double MAX_BORDER = 1 << 28;
    /** Shapes never get enlarged or shrunk more than by this power of 2 for their border. */
    private static final int MAX_ENLARGEMENT = 24;
    /** Enlarged coordinates stay below the next power of 2, which is the limit of {@link OutlineStroker}. */
    private static final int MAX_SIZE_EXPONENT = 21;

    private final ShapeCache shapes;
    private final GlyphMasks glyphMasks;
    private final RunComposer composer;
    private final GlyphProjection projection = new GlyphProjection();
    private final MaskTransform textTransform = new MaskTransform();
    private final MaskTransform borderTransform = new MaskTransform();
    /** The matrix of a glyph on the screen, without the scale of its shape. */
    private final double[] glyphMatrix = new double[9];
    /** The same with the scale and the position of the shape. */
    private final double[] shapeMatrix = new double[9];
    private final double[] workMatrix = new double[9];

    SegmentPainter(@NotNull ShapeCache shapes, @NotNull GlyphMasks glyphMasks, @NotNull RunComposer composer) {
        this.shapes = shapes;
        this.glyphMasks = glyphMasks;
        this.composer = composer;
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
        RunFilter filter = target.filter;
        this.projection.setStyle(style, scale, geometry.aspect);
        double screenX = geometry.stretch(placement.textX);
        int screenY = (int) Math.rint(placement.textY * 64.0);
        // The shadow belongs to the text, so it moves the center of the rotation
        int offsetX = (int) Math.rint((((style.shadowX * scale.borderX()) / geometry.aspect) - placement.centerX) * 64.0);
        int offsetY = (int) Math.rint(((style.shadowY * scale.borderY()) - placement.centerY) * 64.0);
        double errorX = 0.0;
        double errorY = 0.0;
        boolean hasBoxes = filter.box && (filter.hasBorder || filter.hasShadow);
        // The first glyph with a shape decides about the error of all others, even if it's outside of the screen. Otherwise a text would jitter while it moves over the edge.
        boolean first = true;
        this.composer.begin();
        for (int i = segment.firstVisible; i < segment.end; i++) {
            if (line.glyphs[i].hidden || (line.glyphs[i].character == '\n')) continue;
            for (Glyph glyph = line.glyphs[i]; glyph != null; glyph = glyph.next) {
                double x = Math.rint((screenX + ((glyph.x / 64.0) * geometry.aspect)) * 64.0);
                this.projection.project(glyph.x + offsetX, glyph.y + offsetY, glyph.ascent, x, screenY + glyph.y, this.glyphMatrix);
                scaleMatrix(this.glyphMatrix, glyph.scaleX, glyph.scaleY, 0.0, glyph.shapeY, this.shapeMatrix);
                if (segment.karaoke == KaraokeType.FILL) target.leftEdge = Math.min(target.leftEdge, findLeftEdge(glyph.shape, this.shapeMatrix));

                System.arraycopy(this.shapeMatrix, 0, this.workMatrix, 0, 9);
                if (!this.textTransform.round(this.workMatrix, glyph.shape, first ? 0.0 : errorX, first ? 0.0 : errorY)) continue;
                if (first) {
                    errorX = this.textTransform.errorX;
                    errorY = this.textTransform.errorY;
                    first = !hasBoxes && glyph.shape.outline.isEmpty();
                }
                Mask text = this.glyphMasks.get(glyph.shape, this.textTransform, area);
                Mask border = null;
                if (hasBoxes) {
                    border = this.getBox(glyph, style, geometry, scale, errorX, errorY, area);
                } else if (filter.hasBorder && !filter.box) {
                    border = this.getBorder(glyph, style, geometry, scale, errorX, errorY, area, text);
                }
                this.addToComposer(text, border);
            }
        }
        if (this.composer.isEmpty()) return;
        target.masks = this.composer.compose(filter, area);
        target.x = this.composer.getX();
        target.y = this.composer.getY();
    }

    private void addToComposer(@Nullable Mask text, @Nullable Mask border) {
        if ((text == null) && (border == null)) return;
        // The position of something that isn't there must not count for the position of the segment
        MaskTransform textPlace = (text != null) ? this.textTransform : this.borderTransform;
        this.composer.add(text, textPlace.pixelX, textPlace.pixelY, border, this.borderTransform.pixelX, this.borderTransform.pixelY);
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
     * Makes the box behind a glyph for border style 3.
     */
    @Nullable
    private Mask getBox(@NotNull Glyph glyph, @NotNull TextStyle style, @NotNull ScreenGeometry geometry, @NotNull EventScale scale, double errorX, double errorY, @NotNull DrawArea area) {
        // The scale of the text counts twice here. That's a mistake of the first renderer of this format, but scripts got made with it.
        double borderX = Math.max(64.0, ((64.0 * style.borderX * scale.borderX()) / geometry.aspect) * style.scaleX);
        double borderY = Math.max(64.0, (64.0 * style.borderY * scale.borderY()) * style.scaleY);
        int spacing = (glyph.font != null) ? LineLayout.getSpacing(style, scale, geometry.aspect) : 0;
        double width = (spacing + glyph.advance) * style.scaleX;
        double height = (glyph.ascent + glyph.descent) * style.scaleY;
        scaleMatrix(this.glyphMatrix, (width + (2.0 * borderX)) / 64.0, (height + (2.0 * borderY)) / 64.0, -borderX, -borderY - glyph.ascent, this.workMatrix);
        if (!this.borderTransform.round(this.workMatrix, this.shapes.getBox(), errorX, errorY)) return null;
        return this.glyphMasks.get(this.shapes.getBox(), this.borderTransform, area);
    }

    /**
     * Makes the border of a glyph together with its inside. {@link #workMatrix} has to be the matrix that {@link #textTransform} has rounded.
     */
    @Nullable
    private Mask getBorder(@NotNull Glyph glyph, @NotNull TextStyle style, @NotNull ScreenGeometry geometry, @NotNull EventScale scale, double errorX, double errorY, @NotNull DrawArea area, @Nullable Mask text) {
        ShapeOutline shape = glyph.shape;
        if (shape.outline.isEmpty()) return null;
        // The border belongs to the shape before it gets scaled and rotated, so its size has to be the other way around
        double borderX = (64.0 * scale.borderX() * style.borderX) / glyph.scaleX / geometry.aspect;
        double borderY = (64.0 * scale.borderY() * style.borderY) / glyph.scaleY;

        // How far an error of the border can move something on the screen, for each direction. Like in MaskTransform, the closest corner of the box around everything decides.
        double[] matrix = this.workMatrix;
        double radiusX = ((shape.right - shape.left) / 2.0) + borderX + 64.0;
        double radiusY = ((shape.bottom - shape.top) / 2.0) + borderY + 64.0;
        double xx = Math.abs(matrix[0]);
        double xy = Math.abs(matrix[1]);
        double yx = Math.abs(matrix[3]);
        double yy = Math.abs(matrix[4]);
        double zx = Math.abs(matrix[6]);
        double zy = Math.abs(matrix[7]);
        double nearest = matrix[8] - (zx * radiusX) - (zy * radiusY);
        double inverse = 1.0 / Math.max(nearest, matrix[8] / MAX_DEPTH_RATIO);
        double reach = Math.max((xx * radiusX) + (xy * radiusY), (yx * radiusX) + (yy * radiusY)) * inverse;
        double precision = inverse * (ShapeCache.BORDER_PRECISION / BORDER_ERROR);
        int enlargementX = getEnlargement(precision * (Math.max(xx, yx) + (zx * reach)), Math.max(borderX, Math.max(-shape.left, shape.right)));
        int enlargementY = getEnlargement(precision * (Math.max(xy, yy) + (zy * reach)), Math.max(borderY, Math.max(-shape.top, shape.bottom)));
        borderX = Math.scalb(borderX, enlargementX);
        borderY = Math.scalb(borderY, enlargementY);
        if (!(borderX < MAX_BORDER) || !(borderY < MAX_BORDER)) return null;
        int stepsX = (int) Math.rint(borderX / ShapeCache.BORDER_PRECISION);
        int stepsY = (int) Math.rint(borderY / ShapeCache.BORDER_PRECISION);
        if ((stepsX == 0) && (stepsY == 0)) {
            // Too thin to see it. Then the text is its own border.
            this.borderTransform.pixelX = this.textTransform.pixelX;
            this.borderTransform.pixelY = this.textTransform.pixelY;
            return text;
        }

        ShapeOutline border = this.shapes.getBorder(new Border(shape, enlargementX, enlargementY, stepsX, stepsY));
        for (int row = 0; row < 9; row += 3) {
            matrix[row] = Math.scalb(this.shapeMatrix[row], -enlargementX);
            matrix[row + 1] = Math.scalb(this.shapeMatrix[row + 1], -enlargementY);
            matrix[row + 2] = this.shapeMatrix[row + 2];
        }
        if (!this.borderTransform.round(matrix, border, errorX, errorY)) return null;
        return this.glyphMasks.get(border, this.borderTransform, area);
    }

    /**
     * The power of 2 that is just larger than a number, but not so large that the outline can't get a border anymore.
     *
     * @param size The largest coordinate or radius. Extremely large shapes get a less exact border, but relative to their size it's still very exact.
     */
    private static int getEnlargement(double value, double size) {
        return Math.min(Math.clamp(Math.getExponent(value) + 1, -MAX_ENLARGEMENT, MAX_ENLARGEMENT), MAX_SIZE_EXPONENT - Math.getExponent(size));
    }

}
