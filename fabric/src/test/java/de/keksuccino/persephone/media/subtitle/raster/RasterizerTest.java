package de.keksuccino.persephone.media.subtitle.raster;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RasterizerTest {

    private static final int FAR = 10000;

    private final Rasterizer rasterizer = new Rasterizer();
    private final Mask mask = new Mask();

    private boolean fill(Outline outline) {
        return this.rasterizer.fill(outline, -FAR, -FAR, FAR, FAR, this.mask);
    }

    private static Outline rectangle(float left, float top, float right, float bottom) {
        Outline outline = new Outline();
        outline.addRectangle(left, top, right, bottom);
        return outline;
    }

    @Test
    void rectanglesCoverTheExactPartOfEveryPixel() {
        assertTrue(this.fill(rectangle(-2.0F, 3.0F, 18.0F, 5.0F)));
        assertEquals(-2, this.mask.getX());
        assertEquals(3, this.mask.getY());
        assertEquals(20, this.mask.getWidth());
        assertEquals(2, this.mask.getHeight());
        for (int x = -2; x < 18; x++) assertEquals(255, this.mask.get(x, 4));

        // A quarter of a column at the left, three quarters at the right, half of a row at the top
        assertTrue(this.fill(rectangle(1.75F, 0.5F, 12.75F, 2.0F)));
        assertEquals(1, this.mask.getX());
        assertEquals(12, this.mask.getWidth());
        assertEquals(64, this.mask.get(1, 1));
        assertEquals(255, this.mask.get(2, 1));
        assertEquals(192, this.mask.get(12, 1));
        assertEquals(32, this.mask.get(1, 0));
        assertEquals(128, this.mask.get(7, 0));
        assertEquals(96, this.mask.get(12, 0));
        assertEquals(0, this.mask.get(13, 1));
    }

    @Test
    void slopesCoverTheExactPartOfEveryPixel() {
        Outline outline = new Outline();
        outline.moveTo(0.0F, 0.0F);
        outline.lineTo(32.0F, 0.0F);
        outline.lineTo(0.0F, 8.0F);
        this.fill(outline);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 32; x++) {
                // The edge goes down by a quarter of a pixel per column
                double left = 8.0 - (x * 0.25) - y;
                double right = left - 0.25;
                double area = (left <= 0.0) ? 0.0 : ((right >= 1.0) ? 1.0 : ((left + right) * 0.5));
                assertEquals(Math.min(255, (int) (area * 256.0)), this.mask.get(x, y));
            }
        }
    }

    @Test
    void steepSlopesCoverTheExactPartOfEveryPixel() {
        Outline outline = new Outline();
        outline.moveTo(0.0F, 0.0F);
        outline.lineTo(8.125F, 0.0F);
        outline.lineTo(0.125F, 32.0F);
        outline.lineTo(0.0F, 32.0F);
        this.fill(outline);
        for (int y = 0; y < 32; y++) {
            // The edge goes to the left by a quarter of a pixel per row, and crosses the border between two columns in the center of every fourth row
            double right = 8.125 - (y * 0.25);
            for (int x = 0; x < 9; x++) {
                double area = 4.0 * (integral(right - x) - integral(right - 0.25 - x));
                assertEquals(Math.min(255, (int) (area * 256.0)), this.mask.get(x, y));
            }
        }
    }

    /**
     * The integral of what a vertical edge covers when it moves over a pixel from the left to the right.
     */
    private static double integral(double position) {
        return (position <= 0.0) ? 0.0 : ((position >= 1.0) ? (position - 0.5) : (position * position * 0.5));
    }

    @Test
    void curvesHaveTheRightArea() {
        float radius = 40.0F;
        float control = radius * 0.5522848F;
        Outline outline = new Outline();
        outline.moveTo(radius, 0.0F);
        outline.cubicTo(radius, control, control, radius, 0.0F, radius);
        outline.cubicTo(-control, radius, -radius, control, -radius, 0.0F);
        outline.cubicTo(-radius, -control, -control, -radius, 0.0F, -radius);
        outline.cubicTo(control, -radius, radius, -control, radius, 0.0F);
        this.fill(outline);
        assertEquals(Math.PI * radius * radius, area(this.mask), 25.0);

        // The area below a parabola is two thirds of the box around it
        outline.clear();
        outline.moveTo(0.0F, 0.0F);
        outline.quadTo(30.0F, 80.0F, 60.0F, 0.0F);
        this.fill(outline);
        assertEquals(60.0 * 40.0 * 2.0 / 3.0, area(this.mask), 10.0);
    }

    private static double area(Mask mask) {
        long sum = 0L;
        for (int y = 0; y < mask.getHeight(); y++) {
            for (int x = 0; x < mask.getWidth(); x++) sum += mask.get(mask.getX() + x, mask.getY() + y);
        }
        return sum / 255.0;
    }

    @Test
    void theWindingNumberDecidesWhatIsInside() {
        Outline outline = rectangle(0.0F, 0.0F, 30.0F, 30.0F);
        outline.addRectangle(10.0F, 10.0F, 20.0F, 20.0F);
        this.fill(outline);
        assertEquals(255, this.mask.get(15, 15));

        // The same in the other direction is a hole
        outline.clear();
        outline.addRectangle(0.0F, 0.0F, 30.0F, 30.0F);
        outline.moveTo(10.0F, 10.0F);
        outline.lineTo(10.0F, 20.0F);
        outline.lineTo(20.0F, 20.0F);
        outline.lineTo(20.0F, 10.0F);
        this.fill(outline);
        assertEquals(0, this.mask.get(15, 15));
        assertEquals(255, this.mask.get(5, 15));
        assertEquals(255, this.mask.get(25, 15));
    }

    @Test
    void partsDontCutHolesIntoEachOther() {
        Outline outline = rectangle(0.0F, 0.0F, 20.0F, 20.0F);
        outline.startPart();
        outline.moveTo(10.0F, 10.5F);
        outline.lineTo(10.0F, 20.0F);
        outline.lineTo(30.0F, 20.0F);
        outline.lineTo(30.0F, 10.5F);
        this.fill(outline);
        assertEquals(30, this.mask.getWidth());
        assertEquals(255, this.mask.get(15, 15));
        assertEquals(255, this.mask.get(15, 10));
        assertEquals(128, this.mask.get(25, 10));
        assertEquals(0, this.mask.get(25, 9));
    }

    @Test
    void clippingDoesntChangeWhatIsVisible() {
        Random random = new Random(1);
        Mask clipped = new Mask();
        for (int i = 0; i < 200; i++) {
            Outline outline = randomOutline(random, 120.0F);
            this.fill(outline);
            int left = random.nextInt(100) - 10;
            int top = random.nextInt(100) - 10;
            int right = left + 1 + random.nextInt(60);
            int bottom = top + 1 + random.nextInt(60);
            this.rasterizer.fill(outline, left, top, right, bottom, clipped);
            for (int y = top - 2; y < (bottom + 2); y++) {
                for (int x = left - 2; x < (right + 2); x++) {
                    boolean visible = (x >= left) && (x < right) && (y >= top) && (y < bottom);
                    assertEquals(visible ? this.mask.get(x, y) : 0, clipped.get(x, y), 1);
                }
            }
        }
    }

    /**
     * Large shapes get calculated in several bands, their pieces don't.
     */
    @Test
    void largeShapesLookTheSameAsTheirPieces() {
        Random random = new Random(2);
        Mask piece = new Mask();
        for (int i = 0; i < 5; i++) {
            Outline outline = randomOutline(random, 700.0F);
            outline.startPart();
            outline.addRectangle(100.0F, 5.0F, 130.0F, 690.0F);
            outline.transform(1.0, 0.0, -300.0, 0.0, 1.0, -400.0);
            this.fill(outline);
            for (int top = -400; top < 300; top += 100) {
                this.rasterizer.fill(outline, -300, top, 400, top + 90, piece);
                for (int y = top; y < (top + 90); y++) {
                    for (int x = -300; x < 400; x += 3) assertEquals(this.mask.get(x, y), piece.get(x, y), 1);
                }
            }
        }
    }

    private static Outline randomOutline(Random random, float size) {
        Outline outline = new Outline();
        for (int contour = 0; contour < 3; contour++) {
            outline.moveTo(random.nextFloat() * size, random.nextFloat() * size);
            for (int i = 0; i < 4; i++) {
                float x = random.nextFloat() * size;
                float y = random.nextFloat() * size;
                float controlX = random.nextFloat() * size;
                float controlY = random.nextFloat() * size;
                switch (random.nextInt(3)) {
                    case 0 -> outline.lineTo(x, y);
                    case 1 -> outline.quadTo(controlX, controlY, x, y);
                    default -> outline.cubicTo(controlX, controlY, controlY, controlX, x, y);
                }
            }
        }
        return outline;
    }

    @Test
    void hugeAndBrokenShapesAreHarmless() {
        Outline outline = new Outline();
        assertFalse(this.fill(outline));
        outline.moveTo(5.0F, 5.0F);
        outline.lineTo(50.0F, 5.0F);
        assertFalse(this.fill(outline));
        assertTrue(this.mask.isEmpty());
        outline.lineTo(Float.NaN, 20.0F);
        assertFalse(this.fill(outline));
        assertFalse(this.fill(rectangle(0.0F, 0.0F, 1.0E30F, 10.0F)));

        // Far more curves than pixels, nearly all of it isn't visible
        outline.clear();
        outline.moveTo(-4000000.0F, -4000000.0F);
        for (int i = 0; i < 2000; i++) outline.cubicTo(4000000.0F, -4000000.0F, -4000000.0F, 4000000.0F, ((i & 1) == 0) ? 4000000.0F : -4000000.0F, 4000000.0F);
        outline.lineTo(-4000000.0F, 4000000.0F);
        assertTrue(this.rasterizer.fill(outline, 0, 0, 200, 100, this.mask));
        assertEquals(200, this.mask.getWidth());
        assertFalse(this.rasterizer.fill(rectangle(0.0F, 0.0F, 10.0F, 10.0F), 5, 5, 5, 20, this.mask));
        assertFalse(this.rasterizer.fill(rectangle(0.0F, 0.0F, 10.0F, 10.0F), 10, 0, 20, 20, this.mask));
    }

}
