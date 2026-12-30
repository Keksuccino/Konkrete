package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache.Border;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.raster.OutlineStroker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the shapes of a segment with their borders, and lets {@link SegmentComposer} combine them.<br><br>
 *
 * Usage: {@link #begin()}, then one of the methods to add something for every shape, then {@link #finish}. All matrices turn the units of a shape into 1/64 pixels, see {@link MaskTransform}.
 */
public final class ShapePainter {

    /** The error of a border on the screen in 1/64 pixels. */
    private static final double BORDER_ERROR = 8.0;
    private static final double MAX_BORDER = 1 << 28;
    /** Shapes never get enlarged or shrunk more than by this power of 2 for their border. */
    private static final int MAX_ENLARGEMENT = 24;
    /** Enlarged coordinates stay below the next power of 2, which is the limit of {@link OutlineStroker}. */
    private static final int MAX_SIZE_EXPONENT = 21;

    private final ShapeCache shapes;
    private final GlyphMasks glyphMasks;
    private final SegmentComposer composer;
    private final MaskTransform textTransform = new MaskTransform();
    private final MaskTransform borderTransform = new MaskTransform();
    private final double[] workMatrix = new double[9];
    /** What rounding has changed at the position of the first shape. */
    private double errorX;
    private double errorY;
    /** The first shape that isn't empty decides about the error of all others, even if it's outside of the screen. Otherwise a text would jitter while it moves over the edge. */
    private boolean first;

    public ShapePainter(@NotNull ShapeCache shapes, @NotNull GlyphMasks glyphMasks, @NotNull SegmentComposer composer) {
        this.shapes = shapes;
        this.glyphMasks = glyphMasks;
        this.composer = composer;
    }

    /**
     * Starts with a new segment.
     */
    public void begin() {
        this.composer.begin();
        this.errorX = 0.0;
        this.errorY = 0.0;
        this.first = true;
    }

    /**
     * Combines everything since the last {@link #begin()}.
     *
     * @return NULL if nothing is visible.
     */
    @Nullable
    public SegmentMasks finish(@NotNull SegmentFilter filter, @NotNull DrawArea area) {
        return this.composer.isEmpty() ? null : this.composer.compose(filter, area);
    }

    /**
     * Where the masks of the segment are on the screen, in pixels. Only after {@link #finish}, and only if it returned something.
     */
    public int getX() {
        return this.composer.getX();
    }

    public int getY() {
        return this.composer.getY();
    }

    /**
     * Adds a shape without a border.
     *
     * @param area Nothing outside of it gets drawn.
     */
    public void add(@NotNull ShapeOutline shape, double @NotNull [] matrix, @NotNull DrawArea area) {
        if (this.place(shape, matrix, shape.outline.isEmpty())) this.addToComposer(this.glyphMasks.get(shape, this.textTransform, area), null);
    }

    /**
     * Adds a shape and the outline of a border around it.
     *
     * @param borderX How far the border goes to the left and to the right, in the units of the shape.
     */
    public void addWithBorder(@NotNull ShapeOutline shape, double @NotNull [] matrix, double borderX, double borderY, @NotNull DrawArea area) {
        if (!this.place(shape, matrix, shape.outline.isEmpty())) return;
        Mask text = this.glyphMasks.get(shape, this.textTransform, area);
        this.addToComposer(text, this.getBorder(shape, matrix, borderX, borderY, area, text));
    }

    /**
     * Adds a shape with a box behind it, which counts as its border.
     *
     * @param boxMatrix For {@link ShapeCache#getBox()}. Gets changed.
     */
    public void addWithBox(@NotNull ShapeOutline shape, double @NotNull [] matrix, double @NotNull [] boxMatrix, @NotNull DrawArea area) {
        if (!this.place(shape, matrix, false)) return;
        Mask text = this.glyphMasks.get(shape, this.textTransform, area);
        ShapeOutline box = this.shapes.getBox();
        this.addToComposer(text, this.borderTransform.round(boxMatrix, box, this.errorX, this.errorY) ? this.glyphMasks.get(box, this.borderTransform, area) : null);
    }

    /**
     * @param empty If the shape has nothing visible, so it doesn't decide about the error of the others.
     * @return False if it can't get drawn.
     */
    private boolean place(@NotNull ShapeOutline shape, double @NotNull [] matrix, boolean empty) {
        System.arraycopy(matrix, 0, this.workMatrix, 0, 9);
        if (!this.textTransform.round(this.workMatrix, shape, this.first ? 0.0 : this.errorX, this.first ? 0.0 : this.errorY)) return false;
        if (this.first) {
            this.errorX = this.textTransform.errorX;
            this.errorY = this.textTransform.errorY;
            this.first = empty;
        }
        return true;
    }

    private void addToComposer(@Nullable Mask text, @Nullable Mask border) {
        if ((text == null) && (border == null)) return;
        // The position of something that isn't there must not count for the position of the segment
        MaskTransform textPlace = (text != null) ? this.textTransform : this.borderTransform;
        this.composer.add(text, textPlace.pixelX, textPlace.pixelY, border, this.borderTransform.pixelX, this.borderTransform.pixelY);
    }

    /**
     * Makes the border of a shape together with its inside. {@link #workMatrix} has to be the matrix that {@link #textTransform} has rounded.
     *
     * @param shapeMatrix The matrix before that.
     */
    @Nullable
    private Mask getBorder(@NotNull ShapeOutline shape, double @NotNull [] shapeMatrix, double borderX, double borderY, @NotNull DrawArea area, @Nullable Mask text) {
        if (shape.outline.isEmpty()) return null;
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
        double inverse = 1.0 / Math.max(nearest, matrix[8] / MaskTransform.MAX_DEPTH_RATIO);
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
            matrix[row] = Math.scalb(shapeMatrix[row], -enlargementX);
            matrix[row + 1] = Math.scalb(shapeMatrix[row + 1], -enlargementY);
            matrix[row + 2] = shapeMatrix[row + 2];
        }
        if (!this.borderTransform.round(matrix, border, this.errorX, this.errorY)) return null;
        return this.glyphMasks.get(border, this.borderTransform, area);
    }

    /**
     * The power of 2 that is just larger than a number, but not so large that the outline can't get a border anymore.
     *
     * @param size The largest coordinate or radius. Extremely large shapes get a less exact border, but relative to their size it's still very exact.
     */
    private static int getEnlargement(double value, double size) {
        return Math.min(Math.max(-MAX_ENLARGEMENT, Math.min(Math.getExponent(value) + 1, MAX_ENLARGEMENT)), MAX_SIZE_EXPONENT - Math.getExponent(size));
    }

}
