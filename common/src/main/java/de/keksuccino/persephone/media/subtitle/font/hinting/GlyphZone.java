package de.keksuccino.persephone.media.subtitle.font.hinting;

import java.util.Arrays;

/**
 * The points that instructions can work with. There are two zones: the points of the glyph, and the "twilight zone" with points that programs use for their calculations.
 */
final class GlyphZone {

    static final int TOUCHED_X = 1;
    static final int TOUCHED_Y = 2;

    /**
     * Positions before scaling them: units of the font for a simple glyph, and 1/64 pixels for a composite one, see {@link PointInstructions#scale}. They are more exact than the original positions,
     * which are rounded. The twilight zone doesn't use them.
     */
    int[] unscaledX;
    int[] unscaledY;
    /** Positions before running any instructions. In the twilight zone, it's where an instruction placed the point. */
    int[] originalX;
    int[] originalY;
    int[] x;
    int[] y;
    /**
     * {@link #TOUCHED_X} and {@link #TOUCHED_Y} for the directions in which instructions moved a point. IUP moves the points without them later, so they fit to the touched ones, see
     * {@link PointInstructions#interpolateUntouched}.
     */
    byte[] touched;
    boolean[] onCurve;
    /** Including the 4 phantom points at the end of the zone of a glyph. */
    int pointCount;
    /** Index of the last point of every contour. */
    int[] contourEnds = new int[16];
    int contourCount;

    GlyphZone(int size) {
        this.allocate(size);
        this.pointCount = size;
    }

    private void allocate(int size) {
        this.unscaledX = new int[size];
        this.unscaledY = new int[size];
        this.originalX = new int[size];
        this.originalY = new int[size];
        this.x = new int[size];
        this.y = new int[size];
        this.touched = new byte[size];
        this.onCurve = new boolean[size];
    }

    /**
     * Makes space for a glyph. The old content is lost.
     */
    void resize(int points, int contours) {
        if (points > this.x.length) this.allocate(Math.max(points, this.x.length * 2));
        if (contours > this.contourEnds.length) this.contourEnds = new int[Math.max(contours, this.contourEnds.length * 2)];
        this.pointCount = points;
        this.contourCount = contours;
        Arrays.fill(this.touched, 0, points, (byte) 0);
    }

    /**
     * Copies the points of another twilight zone with the same size. What only the zone of a glyph has, like its contours, doesn't get copied.
     */
    void copyFrom(GlyphZone other) {
        System.arraycopy(other.originalX, 0, this.originalX, 0, this.pointCount);
        System.arraycopy(other.originalY, 0, this.originalY, 0, this.pointCount);
        System.arraycopy(other.x, 0, this.x, 0, this.pointCount);
        System.arraycopy(other.y, 0, this.y, 0, this.pointCount);
        System.arraycopy(other.touched, 0, this.touched, 0, this.pointCount);
    }

    boolean contains(int point) {
        return point >= 0 && point < this.pointCount;
    }

}
