package de.keksuccino.persephone.media.subtitle.glyph;

import org.jetbrains.annotations.NotNull;

/**
 * Where and how a shape gets drawn, rounded to steps of about 1/8 pixel. Nobody can see that, but nearly equal transforms become exactly equal by it, so they can share a mask in {@link GlyphMasks}: a
 * letter in the same line looks the same at all places that have the same fraction of a pixel, and a sign that slowly moves or rotates doesn't need a new mask for every frame.<br><br>
 *
 * The matrix has 3x3 numbers, row by row: X and Y are the first two rows, and both get divided by the third one, the depth. It turns the units of the shape into 1/64 pixels. The box of all control points of the shape decides
 * about the precision: the error is the same number of pixels everywhere, so small shapes get by with fewer steps than large ones.
 */
public final class MaskTransform {

    /** The largest error in 1/64 pixels that one rounded number is allowed to cause. */
    private static final double PRECISION = 8.0;
    /** Positions get rounded to 1/8 pixel. */
    private static final int FRACTION_BITS = 3;
    private static final int FRACTION_MASK = (1 << FRACTION_BITS) - 1;
    /** How many 1/64 pixels one step of the position has. */
    private static final int FRACTION_UNIT = 64 >> FRACTION_BITS;
    /** The closest point of a shape counts as at most this much larger than its center. Otherwise the numbers become useless when a shape nearly touches the camera. */
    public static final double MAX_DEPTH_RATIO = 16.0;
    private static final double MAX_VALUE = 1000000.0;

    /** The rounded matrix. The names are the rows and columns. */
    int xx;
    int xy;
    int yx;
    int yy;
    int zx;
    int zy;
    /** The fraction of the position of the center, from 0 to 7. */
    int fractionX;
    int fractionY;
    /** The whole pixels of the position. They aren't part of the look. */
    public int pixelX;
    public int pixelY;
    /** What rounding has changed at the position, in steps of 1/8 pixel. */
    public double errorX;
    public double errorY;

    /**
     * Rounds a matrix.
     *
     * @param matrix Gets changed.
     * @param previousErrorX All shapes of a text have to be moved by the same error, otherwise the distances between letters become uneven. So this is {@link #errorX} of the first one, or 0 for it.
     * @return False if the shape is behind the camera or extremely large.
     */
    public boolean round(double @NotNull [] matrix, @NotNull ShapeOutline shape, double previousErrorX, double previousErrorY) {
        double centerX = (shape.left + shape.right) / 2.0;
        double centerY = (shape.top + shape.bottom) / 2.0;
        // One more pixel, so tiny shapes don't get extreme numbers
        double radiusX = ((shape.right - shape.left) / 2.0) + 64;
        double radiusY = ((shape.bottom - shape.top) / 2.0) + 64;

        // Moves the origin of the shape to its center. Then the last column is the position of the center.
        for (int row = 0; row < 9; row += 3) {
            matrix[row + 2] += (matrix[row] * centerX) + (matrix[row + 1] * centerY);
        }
        double depth = matrix[8];
        if (!(depth > 0.0)) return false;
        double inverse = 1.0 / depth;
        double x = matrix[2] * inverse;
        double y = matrix[5] * inverse;
        // Moves the origin of the result to the center too, so only the shape is left in the matrix
        matrix[0] -= matrix[6] * x;
        matrix[1] -= matrix[7] * x;
        matrix[3] -= matrix[6] * y;
        matrix[4] -= matrix[7] * y;

        x = (x / FRACTION_UNIT) - previousErrorX;
        y = (y / FRACTION_UNIT) - previousErrorY;
        if (!(Math.abs(x) < MAX_VALUE) || !(Math.abs(y) < MAX_VALUE)) return false;
        int roundedX = (int) Math.rint(x);
        int roundedY = (int) Math.rint(y);

        // The error of a number in the matrix gets multiplied with the distance from the center and divided by the depth, so the outermost and closest point of the box decides
        double nearest = depth - (Math.abs(matrix[6]) * radiusX) - (Math.abs(matrix[7]) * radiusY);
        double scale = 1.0 / PRECISION / Math.max(nearest, depth / MAX_DEPTH_RATIO);
        double scaleX = radiusX * scale;
        double scaleY = radiusY * scale;
        double xx = matrix[0] * scaleX;
        double xy = matrix[1] * scaleY;
        double yx = matrix[3] * scaleX;
        double yy = matrix[4] * scaleY;
        if (!(Math.abs(xx) < MAX_VALUE) || !(Math.abs(xy) < MAX_VALUE) || !(Math.abs(yx) < MAX_VALUE) || !(Math.abs(yy) < MAX_VALUE)) return false;
        this.xx = (int) Math.rint(xx);
        this.xy = (int) Math.rint(xy);
        this.yx = (int) Math.rint(yx);
        this.yy = (int) Math.rint(yy);
        // An error of the depth moves a point the more, the farther away from the center it's on the screen
        double depthScale = PRECISION * this.getReach();
        double zx = matrix[6] * scaleX * depthScale;
        double zy = matrix[7] * scaleY * depthScale;
        if (!(Math.abs(zx) < MAX_VALUE) || !(Math.abs(zy) < MAX_VALUE)) return false;
        this.zx = (int) Math.rint(zx);
        this.zy = (int) Math.rint(zy);

        this.errorX = x - roundedX;
        this.errorY = y - roundedY;
        this.pixelX = roundedX >> FRACTION_BITS;
        this.pixelY = roundedY >> FRACTION_BITS;
        this.fractionX = roundedX & FRACTION_MASK;
        this.fractionY = roundedY & FRACTION_MASK;
        return true;
    }

    /**
     * Calculates the matrix that belongs to the rounded numbers. It doesn't contain the whole pixels of the position.
     */
    void restore(@NotNull ShapeOutline shape, double @NotNull [] matrix) {
        double centerX = (shape.left + shape.right) / 2.0;
        double centerY = (shape.top + shape.bottom) / 2.0;
        double radiusX = ((shape.right - shape.left) / 2.0) + 64;
        double radiusY = ((shape.bottom - shape.top) / 2.0) + 64;
        double stepX = PRECISION / radiusX;
        double stepY = PRECISION / radiusY;
        // The scale of the depth can be anything, so the closest point gets a depth of 1
        double depthStep = 1.0 / PRECISION / this.getReach();
        matrix[0] = this.xx * stepX;
        matrix[1] = this.xy * stepY;
        matrix[3] = this.yx * stepX;
        matrix[4] = this.yy * stepY;
        matrix[6] = this.hasPerspective() ? this.zx * stepX * depthStep : 0.0;
        matrix[7] = this.hasPerspective() ? this.zy * stepY * depthStep : 0.0;
        matrix[8] = Math.min(1.0 + (Math.abs(matrix[6]) * radiusX) + (Math.abs(matrix[7]) * radiusY), MAX_DEPTH_RATIO);
        double x = this.fractionX * FRACTION_UNIT;
        double y = this.fractionY * FRACTION_UNIT;
        for (int column = 0; column < 2; column++) {
            matrix[column] += matrix[column + 6] * x;
            matrix[column + 3] += matrix[column + 6] * y;
        }
        matrix[2] = matrix[8] * x;
        matrix[5] = matrix[8] * y;
        for (int row = 0; row < 9; row += 3) {
            matrix[row + 2] -= (matrix[row] * centerX) + (matrix[row + 1] * centerY);
        }
    }

    boolean hasPerspective() {
        return (this.zx != 0) || (this.zy != 0);
    }

    /**
     * How far away from the center the corners of the box are on the screen, in steps of {@link #PRECISION}. 0 for a shape without any size, whose depth doesn't matter.
     */
    private int getReach() {
        return Math.max(Math.abs(this.xx) + Math.abs(this.xy), Math.abs(this.yx) + Math.abs(this.yy));
    }

    boolean looksLike(@NotNull MaskTransform other) {
        return (this.xx == other.xx) && (this.xy == other.xy) && (this.yx == other.yx) && (this.yy == other.yy) && (this.zx == other.zx) && (this.zy == other.zy) && (this.fractionX == other.fractionX) && (this.fractionY == other.fractionY);
    }

    int lookHash() {
        int hash = (this.xx * 31) + this.yy;
        hash = (hash * 31) + this.xy;
        hash = (hash * 31) + this.yx;
        hash = (hash * 31) + this.zx;
        hash = (hash * 31) + this.zy;
        return (hash * 64) + (this.fractionX * 8) + this.fractionY;
    }

    void copyLook(@NotNull MaskTransform other) {
        this.xx = other.xx;
        this.xy = other.xy;
        this.yx = other.yx;
        this.yy = other.yy;
        this.zx = other.zx;
        this.zy = other.zy;
        this.fractionX = other.fractionX;
        this.fractionY = other.fractionY;
    }

}
