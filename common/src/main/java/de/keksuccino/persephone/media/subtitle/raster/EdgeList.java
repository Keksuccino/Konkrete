package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The straight edges of an outline, with coordinates in 1/64 pixels. Curves get split until a line is close enough to them. Edges without height don't get stored, because they don't have any influence on the area.
 */
final class EdgeList {

    /** Bits of a coordinate that are behind the decimal point. */
    static final int FRACTION_BITS = 6;
    static final int ONE = 1 << FRACTION_BITS;
    /** Coordinates have to be smaller than this many pixels. Splitting a curve needs 3 more bits than the coordinates have, and that has to fit into an integer. */
    private static final double COORDINATE_LIMIT = 1 << 22;
    /** A curve becomes a line if its control points are not farther away from it than this. The curve itself is always closer than its control points. */
    private static final int TOLERANCE = ONE / 4;

    /** X and Y of the start, then X and Y of the end of every edge. */
    int[] points = new int[256];
    int count;
    /** Where the edges of every part end. */
    int[] partEnds = new int[2];
    int partCount;
    /** The box around all edges, also the ones that didn't get stored. */
    int left;
    int top;
    int right;
    int bottom;
    /** The clip rectangle. */
    private int clipLeft;
    private int clipTop;
    private int clipRight;
    private int clipBottom;

    /**
     * Replaces everything with the edges of an outline. Edges above, below and at the right of the clip rectangle can't change what is inside of it, so they get left out.
     *
     * @return False if there is nothing that could get drawn, or the shape is unreasonably large.
     */
    boolean read(@NotNull Outline outline, int clipLeft, int clipTop, int clipRight, int clipBottom) {
        this.count = 0;
        this.partCount = 0;
        this.left = Integer.MAX_VALUE;
        this.top = Integer.MAX_VALUE;
        this.right = Integer.MIN_VALUE;
        this.bottom = Integer.MIN_VALUE;
        this.clipLeft = clipLeft << FRACTION_BITS;
        this.clipTop = clipTop << FRACTION_BITS;
        this.clipRight = clipRight << FRACTION_BITS;
        this.clipBottom = clipBottom << FRACTION_BITS;
        float[] coordinates = outline.coordinates;
        for (int i = 0; i < outline.coordinateCount; i++) {
            // Also finds NaN
            if (!(Math.abs(coordinates[i]) < COORDINATE_LIMIT)) return false;
        }
        int startX = 0;
        int startY = 0;
        int x = 0;
        int y = 0;
        int source = 0;
        for (int i = 0; i < outline.commandCount; i++) {
            byte command = outline.commands[i];
            if ((command == Outline.MOVE) || (command == Outline.PART)) {
                this.addLine(x, y, startX, startY);
                if (command == Outline.PART) {
                    this.endPart();
                } else {
                    startX = round(coordinates[source]);
                    startY = round(coordinates[source + 1]);
                }
                x = startX;
                y = startY;
            } else {
                int end = source + (Outline.POINTS[command] * 2);
                int endX = round(coordinates[end - 2]);
                int endY = round(coordinates[end - 1]);
                if (command == Outline.LINE) {
                    this.addLine(x, y, endX, endY);
                } else if (command == Outline.QUADRATIC) {
                    this.addQuadratic(x, y, round(coordinates[source]), round(coordinates[source + 1]), endX, endY);
                } else {
                    this.addCubic(x, y, round(coordinates[source]), round(coordinates[source + 1]), round(coordinates[source + 2]), round(coordinates[source + 3]), endX, endY);
                }
                x = endX;
                y = endY;
            }
            source += Outline.POINTS[command] * 2;
        }
        this.addLine(x, y, startX, startY);
        this.endPart();
        return this.count > 0;
    }

    int getTop(int edge) {
        return Math.min(this.points[(edge * 4) + 1], this.points[(edge * 4) + 3]);
    }

    int getBottom(int edge) {
        return Math.max(this.points[(edge * 4) + 1], this.points[(edge * 4) + 3]);
    }

    private void endPart() {
        if (this.partCount == this.partEnds.length) this.partEnds = Arrays.copyOf(this.partEnds, this.partCount * 2);
        this.partEnds[this.partCount++] = this.count;
    }

    private static int round(float coordinate) {
        return (int) Math.rint(coordinate * (double) ONE);
    }

    private void addLine(int x0, int y0, int x1, int y1) {
        if ((x0 == x1) && (y0 == y1)) return;
        this.left = Math.min(this.left, Math.min(x0, x1));
        this.right = Math.max(this.right, Math.max(x0, x1));
        this.top = Math.min(this.top, Math.min(y0, y1));
        this.bottom = Math.max(this.bottom, Math.max(y0, y1));
        if ((y0 == y1) || (Math.min(x0, x1) >= this.clipRight) || (Math.min(y0, y1) >= this.clipBottom) || (Math.max(y0, y1) <= this.clipTop)) return;
        int target = this.count * 4;
        if (target == this.points.length) this.points = Arrays.copyOf(this.points, target * 2);
        this.points[target] = x0;
        this.points[target + 1] = y0;
        this.points[target + 2] = x1;
        this.points[target + 3] = y1;
        this.count++;
    }

    private void addQuadratic(int x0, int y0, int x1, int y1, int x2, int y2) {
        if (isNearLine(x2 - x0, y2 - y0, x1 - x0, y1 - y0) || this.isOutside(x0, x1, x2, x2, y0, y1, y2, y2)) {
            this.addLine(x0, y0, x2, y2);
            return;
        }
        int startX = x0 + x1;
        int startY = y0 + y1;
        int endX = x1 + x2;
        int endY = y1 + y2;
        int centerX = (startX + endX + 2) >> 2;
        int centerY = (startY + endY + 2) >> 2;
        this.addQuadratic(x0, y0, startX >> 1, startY >> 1, centerX, centerY);
        this.addQuadratic(centerX, centerY, endX >> 1, endY >> 1, x2, y2);
    }

    private void addCubic(int x0, int y0, int x1, int y1, int x2, int y2, int x3, int y3) {
        int x = x3 - x0;
        int y = y3 - y0;
        if ((isNearLine(x, y, x1 - x0, y1 - y0) && isNearLine(x, y, x2 - x0, y2 - y0)) || this.isOutside(x0, x1, x2, x3, y0, y1, y2, y3)) {
            this.addLine(x0, y0, x3, y3);
            return;
        }
        int middleX = x1 + x2 + 2;
        int middleY = y1 + y2 + 2;
        int startX = x0 + x1;
        int startY = y0 + y1;
        int endX = x2 + x3;
        int endY = y2 + y3;
        int beforeX = startX + middleX;
        int beforeY = startY + middleY;
        int afterX = middleX + endX;
        int afterY = middleY + endY;
        // The additions of 2 above are in this sum two times, so subtracting 1 leaves 3. That's a bit less than half of 8, which would round exactly.
        int centerX = (beforeX + afterX - 1) >> 3;
        int centerY = (beforeY + afterY - 1) >> 3;
        this.addCubic(x0, y0, startX >> 1, startY >> 1, beforeX >> 2, beforeY >> 2, centerX, centerY);
        this.addCubic(centerX, centerY, afterX >> 2, afterY >> 2, endX >> 1, endY >> 1, x3, y3);
    }

    /**
     * If a control point is close enough to a line, and not in front of its start or behind its end.
     *
     * @param x End of the line, relative to its start.
     * @param pointX The control point, relative to the start of the line.
     */
    private static boolean isNearLine(int x, int y, int pointX, int pointY) {
        long tolerance = (long) TOLERANCE * Math.max(Math.abs(x), Math.abs(y));
        long along = ((long) x * pointX) + ((long) y * pointY);
        long across = ((long) x * pointY) - ((long) y * pointX);
        return (along >= -tolerance) && (along <= (((long) x * x) + ((long) y * y) + tolerance)) && (Math.abs(across) <= tolerance);
    }

    /**
     * If a curve is completely on one side of the clip rectangle. Then a straight line to its end has the same effect, and huge curves don't need millions of edges.
     */
    private boolean isOutside(int x0, int x1, int x2, int x3, int y0, int y1, int y2, int y3) {
        int minY = Math.min(Math.min(y0, y1), Math.min(y2, y3));
        int maxY = Math.max(Math.max(y0, y1), Math.max(y2, y3));
        if ((minY >= this.clipBottom) || (maxY <= this.clipTop)) return true;
        int minX = Math.min(Math.min(x0, x1), Math.min(x2, x3));
        int maxX = Math.max(Math.max(x0, x1), Math.max(x2, x3));
        return (minX >= this.clipRight) || (maxX <= this.clipLeft);
    }

}
