package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The points of a TrueType glyph, with Y going up. Points that aren't on the curve are the control points of quadratic curves. Between two of them, there is always an invisible point in the middle that is on the curve.
 */
final class GlyphPoints {

    double[] x = new double[256];
    double[] y = new double[256];
    boolean[] onCurve = new boolean[256];
    int count;
    /** Index of the point behind the last one for every contour. */
    int[] contourEnds = new int[16];
    int contourCount;

    void clear() {
        this.count = 0;
        this.contourCount = 0;
    }

    /**
     * Makes space for more points behind the existing ones.
     */
    void reserve(int points, int contours) {
        if (this.count + points > this.x.length) {
            int size = Math.max(this.count + points, this.x.length * 2);
            this.x = Arrays.copyOf(this.x, size);
            this.y = Arrays.copyOf(this.y, size);
            this.onCurve = Arrays.copyOf(this.onCurve, size);
        }
        if (this.contourCount + contours > this.contourEnds.length) this.contourEnds = Arrays.copyOf(this.contourEnds, Math.max(this.contourCount + contours, this.contourEnds.length * 2));
    }

    /**
     * Applies a matrix to all points from an index on.
     */
    void transform(int start, double xx, double xy, double yx, double yy) {
        for (int i = start; i < this.count; i++) {
            double x = this.x[i];
            double y = this.y[i];
            this.x[i] = xx * x + xy * y;
            this.y[i] = yx * x + yy * y;
        }
    }

    void move(int start, double dx, double dy) {
        for (int i = start; i < this.count; i++) {
            this.x[i] += dx;
            this.y[i] += dy;
        }
    }

    /**
     * Turns the points into lines and curves, with Y going down.
     *
     * @return False if there are none.
     */
    boolean addTo(@NotNull Outline target) {
        boolean added = false;
        int start = 0;
        for (int i = 0; i < this.contourCount; i++) {
            int end = this.contourEnds[i];
            // Contours with one or two points have no area. Fonts use them as anchors for their instructions
            if (end - start >= 3) {
                this.addContour(start, end, target);
                added = true;
            }
            start = end;
        }
        return added;
    }

    private void addContour(int start, int end, @NotNull Outline target) {
        int first = start;
        double startX = this.x[start];
        double startY = this.y[start];
        if (this.onCurve[start]) {
            first++;
        } else if (this.onCurve[end - 1]) {
            // The contour can also start at its last point
            end--;
            startX = this.x[end];
            startY = this.y[end];
        } else {
            startX = (startX + this.x[end - 1]) / 2.0D;
            startY = (startY + this.y[end - 1]) / 2.0D;
        }
        target.moveTo((float) startX, (float) -startY);
        boolean control = false;
        double controlX = 0.0D;
        double controlY = 0.0D;
        for (int i = first; i < end; i++) {
            double x = this.x[i];
            double y = this.y[i];
            if (this.onCurve[i]) {
                if (control) target.quadTo((float) controlX, (float) -controlY, (float) x, (float) -y);
                else target.lineTo((float) x, (float) -y);
                control = false;
                continue;
            }
            if (control) target.quadTo((float) controlX, (float) -controlY, (float) ((controlX + x) / 2.0D), (float) (-(controlY + y) / 2.0D));
            controlX = x;
            controlY = y;
            control = true;
        }
        if (control) target.quadTo((float) controlX, (float) -controlY, (float) startX, (float) -startY);
        target.close();
    }

}
