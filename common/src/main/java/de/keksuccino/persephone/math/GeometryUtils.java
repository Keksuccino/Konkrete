package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector2d;

/**
 * Calculates with points and shapes in 2D, mostly for UIs. The Y axis points down like on the screen, so positive rotations turn clockwise.
 */
public final class GeometryUtils {

    private GeometryUtils() {
    }

    // ---------------------------------------- Points ----------------------------------------

    public static double distance(double x1, double y1, double x2, double y2) {
        // Faster than Math.hypot, which is only needed for extremely big or small numbers
        return Math.sqrt(distanceSquared(x1, y1, x2, y2));
    }

    /**
     * Faster than {@link #distance(double, double, double, double)}. Best for comparing distances, for example with the square of a radius.
     */
    public static double distanceSquared(double x1, double y1, double x2, double y2) {
        double distanceX = x2 - x1;
        double distanceY = y2 - y1;
        return (distanceX * distanceX) + (distanceY * distanceY);
    }

    /**
     * Rotates a point around a center.
     *
     * @param result Gets the rotated point, so callers can reuse the same vector.
     * @return The given {@code result}.
     */
    @NotNull
    public static Vector2d rotatePoint(double x, double y, double centerX, double centerY, double degrees, @NotNull Vector2d result) {
        double radians = Math.toRadians(degrees);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double offsetX = x - centerX;
        double offsetY = y - centerY;
        return result.set(centerX + (offsetX * cos) - (offsetY * sin), centerY + (offsetX * sin) + (offsetY * cos));
    }

    // ---------------------------------------- Hit Checks ----------------------------------------

    /**
     * Checks if a point is in a rectangle. The right and bottom edges are not part of it, so a point is never in two rectangles that are next to each other.
     */
    public static boolean isInRect(double pointX, double pointY, double x, double y, double width, double height) {
        return (pointX >= x) && (pointY >= y) && (pointX < (x + width)) && (pointY < (y + height));
    }

    /**
     * Like {@link #isInRect(double, double, double, double, double, double)}, but for a rectangle that is rotated around its center.
     *
     * @param x The left edge of the rectangle without the rotation.
     * @param y The top edge of the rectangle without the rotation.
     * @param degrees Invalid angles ({@code NaN} or infinite) count as no rotation.
     */
    public static boolean isInRotatedRect(double pointX, double pointY, double x, double y, double width, double height, double degrees) {
        // Also true for full turns, which would get tiny rounding errors at the edges, and for invalid angles, because their remainder is NaN
        if (!(Math.abs(degrees % 360.0D) > 0.0D)) return isInRect(pointX, pointY, x, y, width, height);
        // Rotates the point back instead of rotating the rectangle
        double radians = Math.toRadians(degrees);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double halfWidth = width / 2.0D;
        double halfHeight = height / 2.0D;
        double offsetX = pointX - (x + halfWidth);
        double offsetY = pointY - (y + halfHeight);
        return isInRect((offsetX * cos) + (offsetY * sin), (offsetY * cos) - (offsetX * sin), -halfWidth, -halfHeight, width, height);
    }

    /**
     * @return If a point is in a circle or on its edge.
     */
    public static boolean isInCircle(double pointX, double pointY, double centerX, double centerY, double radius) {
        return (radius >= 0.0D) && (distanceSquared(pointX, pointY, centerX, centerY) <= (radius * radius));
    }

    /**
     * @return If two rectangles have a common area. Rectangles that only touch each other don't overlap, and empty ones never do.
     */
    public static boolean rectsOverlap(double x1, double y1, double width1, double height1, double x2, double y2, double width2, double height2) {
        return (Math.min(x1 + width1, x2 + width2) > Math.max(x1, x2)) && (Math.min(y1 + height1, y2 + height2) > Math.max(y1, y2));
    }

    // ---------------------------------------- Aspect Ratio ----------------------------------------

    /**
     * Calculates how to scale content so that it is as big as possible, but still completely fits into an area. The aspect ratio stays the same.<br>
     * Use {@link Math#round(double)} to get a whole-number size. A cast can be one too small, because the result can be something like 122.99999999999999.
     *
     * @return The factor for both the width and the height of the content, or 0 if the content is empty.
     */
    public static double getFitScale(double contentWidth, double contentHeight, double areaWidth, double areaHeight) {
        if (!(contentWidth > 0.0D) || !(contentHeight > 0.0D)) return 0.0D;
        return Math.max(Math.min(areaWidth / contentWidth, areaHeight / contentHeight), 0.0D);
    }

    /**
     * Calculates how to scale content so that it is as small as possible, but still covers a complete area. The aspect ratio stays the same,
     * so parts of the content can be outside of the area.<br>
     * Use {@link Math#round(double)} to get a whole-number size, for the same reason as for {@link #getFitScale(double, double, double, double)}.
     *
     * @return The factor for both the width and the height of the content, or 0 if the content is empty.
     */
    public static double getCoverScale(double contentWidth, double contentHeight, double areaWidth, double areaHeight) {
        if (!(contentWidth > 0.0D) || !(contentHeight > 0.0D)) return 0.0D;
        return Math.max(Math.max(areaWidth / contentWidth, areaHeight / contentHeight), 0.0D);
    }

}
