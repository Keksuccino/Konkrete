package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;

/**
 * Builds one of the two outlines of a border, piece by piece, while {@link OutlineStroker} goes along the contours of the source.<br><br>
 *
 * Normals are vectors with a length of 1 that point away from the source at its left side. They are in a space where the border has a radius of 1, so also elliptic borders are circles in there. A point of the border is the point of the
 * source plus the normal times the radius, or minus it at the other side.
 */
final class BorderSide {

    /** How often an arc can be cut in half. */
    private static final int MAX_ARC_LEVEL = 15;

    /** 1 for the side in the direction of the normals, -1 for the other one. */
    final int sign;
    private Outline target;
    private double radiusX;
    private double radiusY;
    /** If the angle between two normals has a larger cosine than this, the corner is so flat that both lines share one point there and need no arc. */
    private double mergeCosine;
    /**
     * The cosine of the largest angle that a single quadratic curve can cover as an arc without being farther away from the circle than the tolerance. Larger angles get cut in half.<br><br>
     *
     * The formula in {@link #start} comes from the center of the curve, where the error is the largest. Its distance from the center of the circle is {@code (3 + cosine) / sqrt(8 * (1 + cosine))},
     * and that has to be {@code 1 + error}. Only the smallest terms of the solution are missing.
     */
    private double arcCosine;
    /** For every time an arc gets cut in half, the factor that turns the sum of two normals into the normal between them. The last one turns it into the control point of the curve. */
    private final double[] arcFactors = new double[MAX_ARC_LEVEL + 1];
    /** The normal at the end of the last piece. The next one starts with it. */
    private double normalX;
    private double normalY;
    /** Where the contour of the source started. */
    private double firstX;
    private double firstY;
    private double firstNormalX;
    private double firstNormalY;
    /** If no line or curve of the contour had a length so far. */
    private boolean contourEmpty;
    /** If the border left out the start of the contour, or the end of the last piece, because it's inside of something else. */
    private boolean firstSkipped;
    private boolean lastSkipped;
    /** The piece that waits for its end, which is the start of the next one, and its control points. */
    private byte command;
    private double controlX1;
    private double controlY1;
    private double controlX2;
    private double controlY2;
    /** Where the first point of the contour is in the coordinates of the target, or -1 if there is none. */
    private int contourStart;

    BorderSide(int sign) {
        this.sign = sign;
    }

    /**
     * @param error The tolerance relative to the larger radius.
     */
    void start(@NotNull Outline target, double radiusX, double radiusY, double error) {
        this.target = target;
        target.clear();
        this.radiusX = radiusX * this.sign;
        this.radiusY = radiusY * this.sign;
        this.mergeCosine = 1.0 - error;
        this.arcCosine = 1.0 + (8.0 * error) - (4.0 * (1.0 + error) * Math.sqrt(2.0 * error));
        this.contourEmpty = true;
        this.contourStart = -1;
    }

    boolean isContourEmpty() {
        return this.contourEmpty;
    }

    /**
     * If this side is at the inside of a turn.
     *
     * @param sine The cross product of the normals before and after the turn.
     */
    boolean isInside(double sine) {
        return (sine < 0.0) == (this.sign > 0);
    }

    /**
     * Starts a line or curve of the source, and connects it with the last one: with an arc around the outside of the corner, or through the corner itself at its inside.
     */
    void startSegment(double x, double y, double normalX, double normalY) {
        if (this.contourEmpty) {
            this.contourEmpty = false;
            this.firstSkipped = false;
            this.lastSkipped = false;
            this.firstX = x;
            this.firstY = y;
            this.firstNormalX = normalX;
            this.firstNormalY = normalY;
            this.normalX = normalX;
            this.normalY = normalY;
            return;
        }
        double lastX = this.normalX;
        double lastY = this.normalY;
        double cosine = (lastX * normalX) + (lastY * normalY);
        if (cosine > this.mergeCosine) {
            // Nearly the same direction, so both can share a point between them
            double factor = 1.0 / (1.0 + cosine);
            this.normalX = (lastX + normalX) * factor;
            this.normalY = (lastY + normalY) * factor;
            return;
        }
        this.normalX = normalX;
        this.normalY = normalY;
        double sine = (lastX * normalY) - (lastY * normalX);
        if (this.isInside(sine)) {
            if (!this.lastSkipped) this.startPiece(Outline.LINE, x, y, lastX, lastY);
            this.startPiece(Outline.LINE, x, y, 0.0, 0.0);
            this.lastSkipped = true;
            return;
        }
        this.lastSkipped = false;
        this.addArc(x, y, lastX, lastY, normalX, normalY, cosine);
    }

    /**
     * Starts a piece at the end of the last one.
     */
    void continueWith(byte command, double x, double y) {
        this.lastSkipped = false;
        this.startPiece(command, x, y, this.normalX, this.normalY);
    }

    /**
     * Prepares leaving out a part of the source, because the border would go backwards there.
     *
     * @param first If it's at the start of the first segment of a contour.
     */
    void skip(double x, double y, boolean first) {
        if (first) {
            this.firstSkipped = true;
        } else if (!this.lastSkipped) {
            this.startPiece(Outline.LINE, x, y, this.normalX, this.normalY);
        }
        this.lastSkipped = true;
    }

    /**
     * Sets the normal for the start of the next piece.
     */
    void endSegment(double normalX, double normalY) {
        this.normalX = normalX;
        this.normalY = normalY;
    }

    /**
     * Ends the last piece at a point and starts a new one there.
     *
     * @param offsetX The offset from the point of the source, like a normal, but with any length.
     */
    void startPiece(byte command, double x, double y, double offsetX, double offsetY) {
        double startX = x + (offsetX * this.radiusX);
        double startY = y + (offsetY * this.radiusY);
        if (this.contourStart < 0) {
            this.target.moveTo((float) startX, (float) startY);
            this.contourStart = this.target.coordinateCount - 2;
        } else {
            this.endPiece((float) startX, (float) startY);
        }
        this.command = command;
    }

    /**
     * Sets the control point of a quadratic piece, or the first one of a cubic piece.
     */
    void setControl(double x, double y, double offsetX, double offsetY) {
        this.controlX1 = x + (offsetX * this.radiusX);
        this.controlY1 = y + (offsetY * this.radiusY);
    }

    void setSecondControl(double x, double y, double offsetX, double offsetY) {
        this.controlX2 = x + (offsetX * this.radiusX);
        this.controlY2 = y + (offsetY * this.radiusY);
    }

    private void endPiece(float x, float y) {
        switch (this.command) {
            case Outline.LINE -> this.target.lineTo(x, y);
            case Outline.QUADRATIC -> this.target.quadTo((float) this.controlX1, (float) this.controlY1, x, y);
            default -> this.target.cubicTo((float) this.controlX1, (float) this.controlY1, (float) this.controlX2, (float) this.controlY2, x, y);
        }
    }

    /**
     * Ends a contour, after the source went back to its start.
     *
     * @param x The last point, only needed if all points of the contour are the same.
     */
    void endContour(double x, double y) {
        if (this.contourEmpty) {
            // A dot, which only needs one of the two sides
            if (this.sign < 0) return;
            this.addArc(x, y, 1.0, 0.0, 0.0, 1.0, 0.0);
            this.addArc(x, y, 0.0, 1.0, -1.0, 0.0, 0.0);
            this.addArc(x, y, -1.0, 0.0, 0.0, -1.0, 0.0);
            this.addArc(x, y, 0.0, -1.0, 1.0, 0.0, 0.0);
        } else {
            this.startSegment(this.firstX, this.firstY, this.firstNormalX, this.firstNormalY);
            if (!this.lastSkipped) {
                if (this.firstSkipped) {
                    this.startPiece(Outline.LINE, this.firstX, this.firstY, this.firstNormalX, this.firstNormalY);
                } else if (this.contourStart >= 0) {
                    // The first corner can have changed the normal that the contour started with
                    this.target.coordinates[this.contourStart] = (float) (this.firstX + (this.normalX * this.radiusX));
                    this.target.coordinates[this.contourStart + 1] = (float) (this.firstY + (this.normalY * this.radiusY));
                }
            }
            this.contourEmpty = true;
        }
        if (this.contourStart >= 0) this.endPiece(this.target.coordinates[this.contourStart], this.target.coordinates[this.contourStart + 1]);
        this.target.close();
        this.contourStart = -1;
    }

    /**
     * Adds an arc from one normal to another, made of quadratic curves. It doesn't add its end, that's where the next piece starts.
     *
     * @param cosine The one of the angle between both normals.
     */
    private void addArc(double x, double y, double startX, double startY, double endX, double endY, double cosine) {
        double centerX = 0.0;
        double centerY = 0.0;
        boolean wide = cosine < 0.0;
        if (wide) {
            // The sum of the normals would be too small, or even 0 if they are opposite, so this is the direction across to them
            double factor = this.sign * Math.sqrt(0.5 / (1.0 - cosine));
            centerX = (endY - startY) * factor;
            centerY = (startX - endX) * factor;
            cosine = Math.sqrt(Math.max(0.0, 0.5 + (0.5 * cosine)));
        }
        // Every level has the factor that turns the sum of two normals into the normal between them
        int level = 0;
        while ((cosine < this.arcCosine) && (level < MAX_ARC_LEVEL)) {
            double factor = Math.sqrt(0.5 / (1.0 + cosine));
            this.arcFactors[level++] = factor;
            cosine = (1.0 + cosine) * factor;
        }
        // The last one gives the control point of the curve, which is outside of the circle
        this.arcFactors[level] = 1.0 / (1.0 + cosine);
        if (wide) {
            this.splitArc(x, y, startX, startY, centerX, centerY, 0, level);
            this.splitArc(x, y, centerX, centerY, endX, endY, 0, level);
        } else {
            this.splitArc(x, y, startX, startY, endX, endY, 0, level);
        }
    }

    private void splitArc(double x, double y, double startX, double startY, double endX, double endY, int level, int lastLevel) {
        double centerX = (startX + endX) * this.arcFactors[level];
        double centerY = (startY + endY) * this.arcFactors[level];
        if (level < lastLevel) {
            this.splitArc(x, y, startX, startY, centerX, centerY, level + 1, lastLevel);
            this.splitArc(x, y, centerX, centerY, endX, endY, level + 1, lastLevel);
            return;
        }
        this.startPiece(Outline.QUADRATIC, x, y, startX, startY);
        this.setControl(x, y, centerX, centerY);
    }

}
