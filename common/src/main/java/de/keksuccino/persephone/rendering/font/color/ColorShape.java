package de.keksuccino.persephone.rendering.font.color;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.util.Arrays;

/**
 * An outline in the coordinates of a glyph, with Y going up. Contains the original curves, so it's exact at every size.
 */
final class ColorShape {

    /** How far the lines that replace a curve can be away from it, in pixels. Even at a hard edge, that changes a pixel by less than one of 20 steps. */
    private static final double TOLERANCE = 0.05;
    /** More are only necessary for curves that are much larger than the largest picture. */
    private static final int MAX_LINES = 64;

    /** This object, its area and the headers of its arrays. */
    private static final int OBJECT_SIZE = 128;

    /** The segment types of {@link PathIterator}. */
    private final byte[] segments;
    private final float[] points;
    private final Area area;
    private final float density;

    private ColorShape(byte @NotNull [] segments, float @NotNull [] points) {
        this.segments = segments;
        this.points = points;
        this.area = this.calculateArea();
        double size = ((double) this.area.right() - this.area.left()) * ((double) this.area.top() - this.area.bottom());
        this.density = (size > 0.0) ? (float) Math.min(1.0, Math.abs(this.calculateSize()) / size) : 0.0F;
    }

    @NotNull
    private Area calculateArea() {
        float left = Float.POSITIVE_INFINITY;
        float bottom = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float top = Float.NEGATIVE_INFINITY;
        int source = 0;
        for (byte segment : this.segments) {
            int end = source + (getPointCount(segment) * 2);
            if ((segment == PathIterator.SEG_QUADTO) && (source >= 2)) {
                float x = findTurn(this.points[source - 2], this.points[source], this.points[source + 2]);
                float y = findTurn(this.points[source - 1], this.points[source + 1], this.points[source + 3]);
                left = Math.min(left, x);
                right = Math.max(right, x);
                bottom = Math.min(bottom, y);
                top = Math.max(top, y);
                source += 2;
            }
            for (; source < end; source += 2) {
                left = Math.min(left, this.points[source]);
                right = Math.max(right, this.points[source]);
                bottom = Math.min(bottom, this.points[source + 1]);
                top = Math.max(top, this.points[source + 1]);
            }
        }
        return new Area(left, bottom, right, top);
    }

    /**
     * Finds the coordinate where a quadratic curve goes back into the other direction. Returns its end if it never does that.
     */
    private static float findTurn(float start, float control, float end) {
        if (((control >= start) && (control <= end)) || ((control <= start) && (control >= end))) return end;
        double toStart = (double) start - control;
        return (float) (start - ((toStart * toStart) / (toStart + ((double) end - control))));
    }

    /**
     * The size of the area inside of the outline. It's negative if the outline goes clockwise. Calculated from the triangles between every line and the origin, and what the curves add to that.
     */
    private double calculateSize() {
        double sum = 0.0;
        double startX = 0.0;
        double startY = 0.0;
        double x = 0.0;
        double y = 0.0;
        int source = 0;
        for (byte segment : this.segments) {
            int end = source + (getPointCount(segment) * 2);
            boolean curve = (segment == PathIterator.SEG_QUADTO) || (segment == PathIterator.SEG_CUBICTO);
            double x1 = curve ? this.points[source] : x;
            double y1 = curve ? this.points[source + 1] : y;
            // A contour ends where it started, also without a line back
            double nextX = (segment == PathIterator.SEG_CLOSE) ? startX : this.points[end - 2];
            double nextY = (segment == PathIterator.SEG_CLOSE) ? startY : this.points[end - 1];
            if (segment == PathIterator.SEG_MOVETO) {
                sum += cross(x, y, startX, startY);
                startX = nextX;
                startY = nextY;
            } else if (segment == PathIterator.SEG_QUADTO) {
                sum += ((2.0 * cross(x, y, x1, y1)) + (2.0 * cross(x1, y1, nextX, nextY)) + cross(x, y, nextX, nextY)) / 3.0;
            } else if (segment == PathIterator.SEG_CUBICTO) {
                double x2 = this.points[source + 2];
                double y2 = this.points[source + 3];
                sum += ((6.0 * cross(x, y, x1, y1)) + (3.0 * cross(x, y, x2, y2)) + cross(x, y, nextX, nextY) + (3.0 * cross(x1, y1, x2, y2)) + (3.0 * cross(x1, y1, nextX, nextY)) + (6.0 * cross(x2, y2, nextX, nextY))) / 10.0;
            } else {
                sum += cross(x, y, nextX, nextY);
            }
            x = nextX;
            y = nextY;
            source = end;
        }
        return (sum + cross(x, y, startX, startY)) * 0.5;
    }

    private static double cross(double x0, double y0, double x1, double y1) {
        return (x0 * y1) - (x1 * y0);
    }

    @NotNull
    static ColorShape create(@NotNull Shape shape, @NotNull AffineTransform transform) {
        byte[] segments = new byte[32];
        float[] points = new float[128];
        float[] current = new float[6];
        int segmentCount = 0;
        int pointCount = 0;
        for (PathIterator iterator = shape.getPathIterator(transform); !iterator.isDone(); iterator.next()) {
            int segment = iterator.currentSegment(current);
            if (segmentCount == segments.length) segments = Arrays.copyOf(segments, segmentCount * 2);
            if ((pointCount + 6) > points.length) points = Arrays.copyOf(points, points.length * 2);
            segments[segmentCount++] = (byte) segment;
            int size = getPointCount(segment) * 2;
            System.arraycopy(current, 0, points, pointCount, size);
            pointCount += size;
        }
        return new ColorShape(Arrays.copyOf(segments, segmentCount), Arrays.copyOf(points, pointCount));
    }

    private static int getPointCount(int segment) {
        return switch (segment) {
            case PathIterator.SEG_QUADTO -> 2;
            case PathIterator.SEG_CUBICTO -> 3;
            case PathIterator.SEG_CLOSE -> 0;
            default -> 1;
        };
    }

    /**
     * The box around the outline. Only for cubic curves, it also contains the points that define them, so it can be a bit larger.
     */
    @NotNull
    Area area() {
        return this.area;
    }

    /**
     * About how many bytes of memory the shape needs.
     */
    int memorySize() {
        return OBJECT_SIZE + this.segments.length + (this.points.length * Float.BYTES);
    }

    /**
     * Which part of the {@link #area()} is inside of the outline, from 0 to 1.
     */
    float density() {
        return this.density;
    }

    /**
     * Adds the outline in pixels, with Y going down. All curves get replaced by lines, because the rasterizer would use less of them than large pictures need.
     *
     * @param originX where the origin of the glyph is
     */
    void addTo(@NotNull Outline target, double scale, double originX, double originY) {
        float[] points = this.points;
        int source = 0;
        double x = 0.0;
        double y = 0.0;
        for (byte segment : this.segments) {
            if (segment == PathIterator.SEG_CLOSE) {
                target.close();
                continue;
            }
            double x1 = originX + (points[source] * scale);
            double y1 = originY - (points[source + 1] * scale);
            source += 2;
            if (segment == PathIterator.SEG_MOVETO) {
                target.moveTo((float) x1, (float) y1);
                x = x1;
                y = y1;
                continue;
            }
            if (segment == PathIterator.SEG_LINETO) {
                target.lineTo((float) x1, (float) y1);
                x = x1;
                y = y1;
                continue;
            }
            double x2 = originX + (points[source] * scale);
            double y2 = originY - (points[source + 1] * scale);
            source += 2;
            if (segment == PathIterator.SEG_QUADTO) {
                addQuadratic(target, x, y, x1, y1, x2, y2);
                x = x2;
                y = y2;
                continue;
            }
            double x3 = originX + (points[source] * scale);
            double y3 = originY - (points[source + 1] * scale);
            source += 2;
            addCubic(target, x, y, x1, y1, x2, y2, x3, y3);
            x = x3;
            y = y3;
        }
    }

    private static void addQuadratic(Outline target, double x0, double y0, double x1, double y1, double x2, double y2) {
        double bendX = x0 - (2.0 * x1) + x2;
        double bendY = y0 - (2.0 * y1) + y2;
        // The middle of the curve is a quarter of the bend away from a straight line, and every split divides that by 4
        int lines = getLineCount((Math.abs(bendX) + Math.abs(bendY)) * 0.25);
        for (int i = 1; i < lines; i++) {
            double t = (double) i / lines;
            target.lineTo((float) (x0 + (t * ((2.0 * (x1 - x0)) + (t * bendX)))), (float) (y0 + (t * ((2.0 * (y1 - y0)) + (t * bendY)))));
        }
        target.lineTo((float) x2, (float) y2);
    }

    private static void addCubic(Outline target, double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3) {
        double startBend = Math.abs(x0 - (2.0 * x1) + x2) + Math.abs(y0 - (2.0 * y1) + y2);
        double endBend = Math.abs(x1 - (2.0 * x2) + x3) + Math.abs(y1 - (2.0 * y2) + y3);
        int lines = getLineCount(Math.max(startBend, endBend) * 0.75);
        for (int i = 1; i < lines; i++) {
            double t = (double) i / lines;
            double s = 1.0 - t;
            double a = s * s * s;
            double b = 3.0 * s * s * t;
            double c = 3.0 * s * t * t;
            double d = t * t * t;
            target.lineTo((float) ((a * x0) + (b * x1) + (c * x2) + (d * x3)), (float) ((a * y0) + (b * y1) + (c * y2) + (d * y3)));
        }
        target.lineTo((float) x3, (float) y3);
    }

    /**
     * @param distance the largest distance between the curve and a single line, in pixels
     */
    private static int getLineCount(double distance) {
        return (distance <= TOLERANCE) ? 1 : (int) Math.min(MAX_LINES, Math.ceil(Math.sqrt(distance / TOLERANCE)));
    }

}
