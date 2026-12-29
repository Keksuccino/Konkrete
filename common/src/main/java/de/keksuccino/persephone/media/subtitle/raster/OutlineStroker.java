package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;

/**
 * Makes the borders around outlines. Keeps memory for its calculations, so use one object for everything that happens on the same thread.<br><br>
 *
 * It walks along every contour of the source two times, and draws a line with the distance of the border next to it, first at the left side and then at the right side. One of them is outside of the shape and is what people see. The other one is
 * needed for shapes that overlap themselves, because there it isn't clear which side is the outside. Every one of the two lines becomes a part of the result.
 */
public final class OutlineStroker {

    /** Coordinates and radii have to be smaller than this. */
    private static final float LIMIT = 1 << 22;
    /** The smallest tolerance relative to the radius. The coordinates of the result are floats, which aren't more exact than this, so more curves would only need memory. */
    private static final double MIN_ERROR = 1.0 / (1 << 24);

    private final BorderCurves curves = new BorderCurves();
    private final BorderSide left = new BorderSide(1);
    private final BorderSide right = new BorderSide(-1);
    private final Outline rightOutline = new Outline();
    /** The size of the space where the border has a radius of 1, relative to the outline. */
    private double scaleX;
    private double scaleY;
    private double tolerance;
    /** The last point of the source. */
    private double x;
    private double y;

    /**
     * Makes an outline that covers everything that is inside of the source or not farther away from its contours than the radius, with round corners. So the result is the border together with the inside of the shape.
     *
     * @param radiusX How thick the border is at the left and right side. It can be different from the one at the top and bottom, and one of them can be 0.
     * @param tolerance How far the result can be away from the exact border, in the units of the outline. Details of the source that are smaller than this get ignored too. A quarter of a pixel is a good value.
     * @param target Gets cleared first, so it must not be the source. It has two parts afterwards.
     * @return False if there is no border, because the source is empty, both radii are 0, or a number isn't usable (a negative radius, a tolerance of 0, or anything from 4194304 on). The target is
     * empty then, also if the source isn't. So draw the source itself in this case.
     */
    public boolean stroke(@NotNull Outline source, float radiusX, float radiusY, float tolerance, @NotNull Outline target) {
        target.clear();
        float radius = Math.max(radiusX, radiusY);
        if (!((radius > 0.0F) && (radius < LIMIT) && (Math.min(radiusX, radiusY) >= 0.0F) && (tolerance > 0.0F)) || source.isEmpty()) return false;
        for (int i = 0; i < source.coordinateCount; i++) {
            if (!(Math.abs(source.coordinates[i]) < LIMIT)) return false;
        }
        this.tolerance = Math.min(radius, tolerance);
        this.scaleX = 1.0 / Math.max(this.tolerance, radiusX);
        this.scaleY = 1.0 / Math.max(this.tolerance, radiusY);
        double error = Math.max(MIN_ERROR, this.tolerance / radius);
        this.curves.setError(error);
        this.left.start(target, radiusX, radiusY, error);
        this.follow(source, this.left);
        this.right.start(this.rightOutline, radiusX, radiusY, error);
        this.follow(source, this.right);
        target.startPart();
        target.add(this.rightOutline);
        return true;
    }

    private void follow(Outline source, BorderSide side) {
        float[] coordinates = source.coordinates;
        double startX = 0.0;
        double startY = 0.0;
        boolean contourOpen = false;
        int position = 0;
        for (int i = 0; i < source.commandCount; i++) {
            byte command = source.commands[i];
            if ((command == Outline.MOVE) || (command == Outline.PART)) {
                if (contourOpen) this.endContour(side, startX, startY);
                contourOpen = false;
                if (command == Outline.MOVE) {
                    startX = coordinates[position];
                    startY = coordinates[position + 1];
                    this.x = startX;
                    this.y = startY;
                }
            } else {
                contourOpen = true;
                if (command == Outline.LINE) {
                    this.addLine(side, coordinates[position], coordinates[position + 1]);
                } else if (command == Outline.QUADRATIC) {
                    this.addQuadratic(side, coordinates[position], coordinates[position + 1], coordinates[position + 2], coordinates[position + 3]);
                } else {
                    this.addCubic(side, coordinates[position], coordinates[position + 1], coordinates[position + 2], coordinates[position + 3], coordinates[position + 4], coordinates[position + 5]);
                }
            }
            position += Outline.POINTS[command] * 2;
        }
        if (contourOpen) this.endContour(side, startX, startY);
    }

    private void endContour(BorderSide side, double startX, double startY) {
        this.addLine(side, startX, startY);
        side.endContour(this.x, this.y);
    }

    /**
     * If a vector is so short that its direction doesn't mean anything.
     */
    private boolean isTiny(double x, double y) {
        return (Math.abs(x) < this.tolerance) && (Math.abs(y) < this.tolerance);
    }

    private void addLine(BorderSide side, double endX, double endY) {
        double deltaX = endX - this.x;
        double deltaY = endY - this.y;
        if (this.isTiny(deltaX, deltaY)) return;
        double normalX = deltaY * this.scaleY;
        double normalY = -deltaX * this.scaleX;
        double length = Math.sqrt((normalX * normalX) + (normalY * normalY));
        normalX /= length;
        normalY /= length;
        side.startSegment(this.x, this.y, normalX, normalY);
        side.continueWith(Outline.LINE, this.x, this.y);
        side.endSegment(normalX, normalY);
        this.x = endX;
        this.y = endY;
    }

    private void addQuadratic(BorderSide side, double controlX, double controlY, double endX, double endY) {
        if (this.isTiny(controlX - this.x, controlY - this.y) || this.isTiny(endX - controlX, endY - controlY)) {
            this.addLine(side, endX, endY);
            return;
        }
        this.curves.setPoint(0, this.x, this.y);
        this.curves.setPoint(1, controlX, controlY);
        this.curves.setPoint(2, endX, endY);
        this.setDirection(0, controlX - this.x, controlY - this.y);
        this.setDirection(1, endX - controlX, endY - controlY);
        this.curves.addQuadratic(side);
        this.x = endX;
        this.y = endY;
    }

    private void addCubic(BorderSide side, double controlX1, double controlY1, double controlX2, double controlY2, double endX, double endY) {
        // A control point at the same place as an end doesn't have a direction, so the other one replaces it
        boolean startMissing = this.isTiny(controlX1 - this.x, controlY1 - this.y);
        boolean endMissing = this.isTiny(endX - controlX2, endY - controlY2);
        double firstX = startMissing ? controlX2 : controlX1;
        double firstY = startMissing ? controlY2 : controlY1;
        double lastX = endMissing ? controlX1 : controlX2;
        double lastY = endMissing ? controlY1 : controlY2;
        if ((startMissing && endMissing) || (startMissing && this.isTiny(controlX2 - this.x, controlY2 - this.y)) || (endMissing && this.isTiny(endX - controlX1, endY - controlY1))) {
            this.addLine(side, endX, endY);
            return;
        }
        this.curves.setPoint(0, this.x, this.y);
        this.curves.setPoint(1, controlX1, controlY1);
        this.curves.setPoint(2, controlX2, controlY2);
        this.curves.setPoint(3, endX, endY);
        this.setDirection(0, firstX - this.x, firstY - this.y);
        this.setDirection(1, (endMissing ? endX : controlX2) - (startMissing ? this.x : controlX1), (endMissing ? endY : controlY2) - (startMissing ? this.y : controlY1));
        this.setDirection(2, endX - lastX, endY - lastY);
        this.curves.addCubic(side);
        this.x = endX;
        this.y = endY;
    }

    private void setDirection(int index, double x, double y) {
        this.curves.setDirection(index, y * this.scaleY, -x * this.scaleX);
    }

}
