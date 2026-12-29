package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.util.Arrays;

/**
 * What shapes get filled with. All colors are ARGB with premultiplied alpha.
 */
sealed interface ColorBrush {

    /** Stands for angles, distances and matrices that are so small that nothing would be visible. */
    double TINY = 1.0E-9;

    /**
     * Calculates the colors of pixels that are next to each other.
     *
     * @param x the center of the first pixel in the coordinates of the glyph, with Y going up
     * @param step the distance to the next pixel
     */
    void fillRow(double x, double y, double step, int @NotNull [] target, int start, int end);

    record Solid(int color) implements ColorBrush {

        /**
         * @param color without premultiplied alpha
         */
        @NotNull
        static ColorBrush create(int color) {
            return new Solid(Pixels.premultiply(color));
        }

        @Override
        public void fillRow(double x, double y, double step, int @NotNull [] target, int start, int end) {
            Arrays.fill(target, start, end, this.color);
        }

    }

    /**
     * A gradient along a line. The position on it is {@code x * offsetX + y * offsetY + offset}.
     */
    record Linear(@NotNull ColorLine line, double offsetX, double offsetY, double offset) implements ColorBrush {

        /**
         * The gradient goes from the first to the second point. The third point turns the direction in which the colors stay the same, which is the line from the first point to it.
         *
         * @return NULL if the points don't define a gradient
         */
        @Nullable
        static ColorBrush create(@NotNull ColorLine line, double x0, double y0, double x1, double y1, double x2, double y2, @NotNull AffineTransform transform) {
            double normalX = y0 - y2;
            double normalY = x2 - x0;
            double length = ((x1 - x0) * normalX) + ((y1 - y0) * normalY);
            AffineTransform inverse = invert(transform);
            if ((Math.abs(length) < TINY) || (inverse == null)) return null;
            normalX /= length;
            normalY /= length;
            return new Linear(line, (inverse.getScaleX() * normalX) + (inverse.getShearY() * normalY), (inverse.getShearX() * normalX) + (inverse.getScaleY() * normalY),
                    ((inverse.getTranslateX() - x0) * normalX) + ((inverse.getTranslateY() - y0) * normalY));
        }

        @Override
        public void fillRow(double x, double y, double step, int @NotNull [] target, int start, int end) {
            double position = (x * this.offsetX) + (y * this.offsetY) + this.offset;
            double change = step * this.offsetX;
            for (int i = start; i < end; i++) {
                target[i] = this.line.getColor(position + ((i - start) * change));
            }
        }

    }

    /**
     * A gradient from one circle to another one. Imagine a circle that moves and grows from the first one to the second one, and also before and behind them: every point has the color of the last circle that goes through it.
     */
    record Radial(@NotNull ColorLine line, double x0, double y0, double r0, double distanceX, double distanceY, double growth, @NotNull AffineTransform inverse) implements ColorBrush {

        @Nullable
        static ColorBrush create(@NotNull ColorLine line, double x0, double y0, double r0, double x1, double y1, double r1, @NotNull AffineTransform transform) {
            AffineTransform inverse = invert(transform);
            if ((inverse == null) || ((x0 == x1) && (y0 == y1) && (r0 == r1))) return null;
            return new Radial(line, x0, y0, r0, x1 - x0, y1 - y0, r1 - r0, inverse);
        }

        @Override
        public void fillRow(double x, double y, double step, int @NotNull [] target, int start, int end) {
            double startX = (this.inverse.getScaleX() * x) + (this.inverse.getShearX() * y) + this.inverse.getTranslateX() - this.x0;
            double startY = (this.inverse.getShearY() * x) + (this.inverse.getScaleY() * y) + this.inverse.getTranslateY() - this.y0;
            double stepX = this.inverse.getScaleX() * step;
            double stepY = this.inverse.getShearY() * step;
            // The circles that go through a point are the solutions of a * t * t - 2 * b * t + c = 0
            double a = (this.distanceX * this.distanceX) + (this.distanceY * this.distanceY) - (this.growth * this.growth);
            boolean linear = Math.abs(a) < TINY;
            double factor = linear ? 0.0 : (1.0 / a);
            for (int i = start; i < end; i++) {
                double pointX = startX + ((i - start) * stepX);
                double pointY = startY + ((i - start) * stepY);
                double b = (pointX * this.distanceX) + (pointY * this.distanceY) + (this.r0 * this.growth);
                double c = (pointX * pointX) + (pointY * pointY) - (this.r0 * this.r0);
                double position;
                if (linear) {
                    position = c / (2.0 * b);
                } else {
                    double root = Math.sqrt((b * b) - (a * c));
                    position = (b * factor) + Math.abs(root * factor);
                    // Circles need a radius, so the other one is the last one then
                    if (!((this.r0 + (position * this.growth)) > 0.0)) position = (b * factor) - Math.abs(root * factor);
                }
                // Also false for NaN, which means that there is no circle at all
                target[i] = ((this.r0 + (position * this.growth)) > 0.0) ? this.line.getColor(position) : 0;
            }
        }

    }

    /**
     * A gradient around a point. The angles are full rotations, counterclockwise from the direction of the X axis.
     */
    record Sweep(@NotNull ColorLine line, double centerX, double centerY, double startAngle, double factor, @NotNull AffineTransform inverse) implements ColorBrush {

        private static final double ROTATIONS_PER_RADIAN = 0.5 / Math.PI;

        @Nullable
        static ColorBrush create(@NotNull ColorLine line, double centerX, double centerY, double startAngle, double endAngle, @NotNull AffineTransform transform) {
            AffineTransform inverse = invert(transform);
            double range = endAngle - startAngle;
            if (inverse == null) return null;
            // Without a range, everything before the angle has the first color, and everything after it the last one
            if ((Math.abs(range) < TINY) && !line.isPadded()) return null;
            return new Sweep(line, centerX, centerY, startAngle, (Math.abs(range) < TINY) ? (1.0 / TINY) : (1.0 / range), inverse);
        }

        @Override
        public void fillRow(double x, double y, double step, int @NotNull [] target, int start, int end) {
            double startX = (this.inverse.getScaleX() * x) + (this.inverse.getShearX() * y) + this.inverse.getTranslateX() - this.centerX;
            double startY = (this.inverse.getShearY() * x) + (this.inverse.getScaleY() * y) + this.inverse.getTranslateY() - this.centerY;
            double stepX = this.inverse.getScaleX() * step;
            double stepY = this.inverse.getShearY() * step;
            for (int i = start; i < end; i++) {
                double angle = Math.atan2(startY + ((i - start) * stepY), startX + ((i - start) * stepX)) * ROTATIONS_PER_RADIAN;
                if (angle < 0.0) angle += 1.0;
                target[i] = this.line.getColor((angle - this.startAngle) * this.factor);
            }
        }

    }

    /**
     * Returns NULL if the transformation makes everything invisible.
     */
    @Nullable
    private static AffineTransform invert(@NotNull AffineTransform transform) {
        try {
            return (Math.abs(transform.getDeterminant()) < TINY) ? null : transform.createInverse();
        } catch (NoninvertibleTransformException ex) {
            return null;
        }
    }

}
