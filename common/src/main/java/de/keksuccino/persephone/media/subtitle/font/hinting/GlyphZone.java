package de.keksuccino.persephone.media.subtitle.font.hinting;

import java.util.Arrays;

/**
 * The points that instructions can work with. There are two zones: the points of the glyph, and the "twilight zone" with points that programs use for their calculations.
 */
final class GlyphZone {

    static final int TOUCHED_X = 1;
    static final int TOUCHED_Y = 2;

    /** Positions in units of the font. The twilight zone doesn't have them. */
    int[] unscaledX;
    int[] unscaledY;
    /** Positions before running any instructions. */
    int[] originalX;
    int[] originalY;
    int[] x;
    int[] y;
    /** In which directions instructions moved a point. The others follow them later. */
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
     * Copies everything from another zone of the same size.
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
