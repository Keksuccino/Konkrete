package de.keksuccino.persephone.media.subtitle.raster;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutlineStrokerTest {

    private static final int FAR = 10000;
    private static final float TOLERANCE = 0.25F;

    private final OutlineStroker stroker = new OutlineStroker();
    private final Rasterizer rasterizer = new Rasterizer();
    private final Outline border = new Outline();

    private Mask stroke(Outline outline, float radiusX, float radiusY) {
        assertTrue(this.stroker.stroke(outline, radiusX, radiusY, TOLERANCE, this.border));
        return this.fill(this.border);
    }

    private Mask fill(Outline outline) {
        Mask mask = new Mask();
        this.rasterizer.fill(outline, -FAR, -FAR, FAR, FAR, mask);
        return mask;
    }

    private static double area(Mask mask) {
        long sum = 0L;
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) sum += mask.get(mask.getX() + x, mask.getY() + y);
        }
        return sum / 255.0;
    }

    @Test
    void bordersOfRectanglesHaveRoundCorners() {
        Outline outline = new Outline();
        outline.addRectangle(0.0F, 0.0F, 100.0F, 50.0F);
        assertEquals((120.0 * 70.0) - ((4.0 - Math.PI) * 100.0), area(this.stroke(outline, 10.0F, 10.0F)), 8.0);
        Mask ellipse = this.stroke(outline, 20.0F, 5.0F);
        assertEquals(-20, ellipse.getX());
        assertEquals(-5, ellipse.getY());
        assertEquals((140.0 * 60.0) - ((4.0 - Math.PI) * 100.0), area(ellipse), 8.0);
        assertEquals(120.0 * 50.0, area(this.stroke(outline, 10.0F, 0.0F)), 8.0);
    }

    @Test
    void holesGetSmallerAndDisappear() {
        Outline outline = new Outline();
        outline.addRectangle(0.0F, 0.0F, 60.0F, 60.0F);
        outline.moveTo(20.0F, 20.0F);
        outline.lineTo(20.0F, 40.0F);
        outline.lineTo(40.0F, 40.0F);
        outline.lineTo(40.0F, 20.0F);
        Mask mask = this.stroke(outline, 4.0F, 4.0F);
        assertEquals((68.0 * 68.0) - ((4.0 - Math.PI) * 16.0) - (12.0 * 12.0), area(mask), 6.0);
        assertEquals(255, mask.get(23, 30));
        assertEquals(0, mask.get(24, 30));
        assertEquals(255, this.stroke(outline, 11.0F, 11.0F).get(30, 30));
    }

    @Test
    void dotsAndLinesHaveBordersToo() {
        Outline outline = new Outline();
        outline.moveTo(50.0F, 50.0F);
        outline.lineTo(50.0F, 50.0F);
        assertEquals(Math.PI * 400.0, area(this.stroke(outline, 20.0F, 20.0F)), 8.0);
        outline.clear();
        outline.moveTo(0.0F, 0.0F);
        outline.lineTo(60.0F, 0.0F);
        assertEquals((Math.PI * 100.0) + (60.0 * 20.0), area(this.stroke(outline, 10.0F, 10.0F)), 6.0);
    }

    /**
     * Compares the border of random shapes with circles around many points of their contours.
     */
    @Test
    void curvesKeepTheRightDistance() {
        Random random = new Random(11);
        for (int i = 0; i < 40; i++) {
            float radius = 1.0F + (random.nextFloat() * 14.0F);
            Outline outline = new Outline();
            float x = random.nextFloat() * 80.0F;
            float y = random.nextFloat() * 80.0F;
            outline.moveTo(x, y);
            float[] points = new float[16];
            for (int k = 0; k < points.length; k++) points[k] = random.nextFloat() * 80.0F;
            outline.quadTo(points[0], points[1], points[2], points[3]);
            outline.cubicTo(points[4], points[5], points[6], points[7], points[8], points[9]);
            outline.lineTo(x, y);
            Mask shape = this.fill(outline);
            Mask mask = this.stroke(outline, radius, radius);
            for (int row = -20; row < 100; row += 3) {
                for (int column = -20; column < 100; column += 3) {
                    double centerX = column + 0.5;
                    double centerY = row + 0.5;
                    double distance = Double.MAX_VALUE;
                    for (int step = 0; step <= 200; step++) {
                        double t = step / 200.0;
                        double s = 1.0 - t;
                        distance = Math.min(distance, Math.hypot((s * s * x) + (2.0 * s * t * points[0]) + (t * t * points[2]) - centerX, (s * s * y) + (2.0 * s * t * points[1]) + (t * t * points[3]) - centerY));
                        distance = Math.min(distance, Math.hypot((s * s * s * points[2]) + (3.0 * s * s * t * points[4]) + (3.0 * s * t * t * points[6]) + (t * t * t * points[8]) - centerX, (s * s * s * points[3]) + (3.0 * s * s * t * points[5]) + (3.0 * s * t * t * points[7]) + (t * t * t * points[9]) - centerY));
                        distance = Math.min(distance, Math.hypot((s * points[8]) + (t * x) - centerX, (s * points[9]) + (t * y) - centerY));
                    }
                    // Pixels at the edge can be anything
                    if ((distance < (radius - 1.2)) || (shape.get(column, row) == 255)) assertEquals(255, mask.get(column, row));
                    if ((distance > (radius + 1.2)) && (shape.get(column, row) == 0)) assertEquals(0, mask.get(column, row));
                }
            }
        }
    }

    @Test
    void brokenInputGivesNothing() {
        Outline outline = new Outline();
        assertFalse(this.stroker.stroke(outline, 5.0F, 5.0F, TOLERANCE, this.border));
        outline.addRectangle(0.0F, 0.0F, 10.0F, 10.0F);
        assertFalse(this.stroker.stroke(outline, 0.0F, 0.0F, TOLERANCE, this.border));
        assertFalse(this.stroker.stroke(outline, Float.NaN, 5.0F, TOLERANCE, this.border));
        assertTrue(this.stroker.stroke(outline, 0.01F, 0.01F, TOLERANCE, this.border));
        outline.cubicTo(0.0F, Float.NaN, 5.0F, 5.0F, 1.0F, 1.0F);
        assertFalse(this.stroker.stroke(outline, 5.0F, 5.0F, TOLERANCE, this.border));
        assertTrue(this.border.isEmpty());
    }

    @Test
    void theToleranceCantMakeEndlessCurves() {
        Outline outline = new Outline();
        outline.moveTo(0.0F, 0.0F);
        outline.quadTo(50.0F, 100.0F, 100.0F, 0.0F);
        outline.cubicTo(90.0F, -40.0F, 10.0F, -60.0F, 0.0F, 0.0F);
        assertTrue(this.stroker.stroke(outline, 4000000.0F, 1000.0F, 1.0E-12F, this.border));
        assertTrue(this.border.getPointCount() < 20000);
    }

}
