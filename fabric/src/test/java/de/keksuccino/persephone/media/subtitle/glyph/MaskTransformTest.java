package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskTransformTest {

    private static final double[] SCALE = {0.2, 0.0, 0.0, 0.0, 0.2, 0.0, 0.0, 0.0, 1.0};

    private static ShapeOutline createShape(float left, float top, float right, float bottom) {
        Outline outline = new Outline();
        outline.addRectangle(left, top, right, bottom);
        return new ShapeOutline(outline, 1.0);
    }

    private static double[] move(double[] matrix, double x, double y) {
        double[] moved = matrix.clone();
        moved[2] = x;
        moved[5] = y;
        return moved;
    }

    private static double[] project(double[] matrix, double x, double y) {
        double depth = (matrix[6] * x) + (matrix[7] * y) + matrix[8];
        return new double[] {((matrix[0] * x) + (matrix[1] * y) + matrix[2]) / depth, ((matrix[3] * x) + (matrix[4] * y) + matrix[5]) / depth};
    }

    @Test
    void roundingMovesNoCornerVisibly() {
        Random random = new Random(3L);
        MaskTransform transform = new MaskTransform();
        double[] restored = new double[9];
        for (int i = 0; i < 2000; i++) {
            ShapeOutline shape = createShape(-random.nextInt(3000), -random.nextInt(9000), random.nextInt(9000), random.nextInt(3000));
            double[] matrix = new double[9];
            for (int j = 0; j < 6; j++) matrix[j] = (random.nextDouble() - 0.5) * (((j % 3) == 2) ? 50000 : 1);
            matrix[6] = (random.nextDouble() - 0.5) * 2.0e-5;
            matrix[7] = (random.nextDouble() - 0.5) * 2.0e-5;
            matrix[8] = 1.0;
            assertTrue(transform.round(matrix.clone(), shape, 0.0, 0.0));
            transform.restore(shape, restored);
            for (double x : new double[] {shape.left, shape.right}) {
                for (double y : new double[] {shape.top, shape.bottom}) {
                    double[] expected = project(matrix, x, y);
                    double[] actual = project(restored, x, y);
                    // Less than half a pixel, normally much less
                    assertEquals(expected[0], actual[0] + (transform.pixelX * 64), 30.0);
                    assertEquals(expected[1], actual[1] + (transform.pixelY * 64), 30.0);
                }
            }
        }
    }

    @Test
    void wholePixelsDoNotChangeTheLook() {
        ShapeOutline shape = createShape(100, -8000, 5000, 200);
        MaskTransform first = new MaskTransform();
        MaskTransform second = new MaskTransform();
        assertTrue(first.round(move(SCALE, 1000, 2000), shape, 0.0, 0.0));
        assertTrue(second.round(move(SCALE, 1000 + (64 * 7), 2000 - (64 * 3)), shape, 0.0, 0.0));
        assertTrue(first.looksLike(second));
        assertEquals(first.lookHash(), second.lookHash());
        assertEquals(first.pixelX + 7, second.pixelX);
        assertEquals(first.pixelY - 3, second.pixelY);
        assertTrue(second.round(move(SCALE, 1016, 2000), shape, 0.0, 0.0));
        assertFalse(first.looksLike(second));
    }

    @Test
    void shapesOfATextMoveByTheSameError() {
        ShapeOutline shape = createShape(0, -8000, 5000, 0);
        MaskTransform first = new MaskTransform();
        MaskTransform next = new MaskTransform();
        for (int offset = 0; offset < 64; offset++) {
            assertTrue(first.round(move(SCALE, offset, 0), shape, 0.0, 0.0));
            // 20 pixels further, so the distance must stay exactly the same
            assertTrue(next.round(move(SCALE, offset + (20 * 64), 0), shape, first.errorX, first.errorY));
            assertEquals(20 * 8, ((next.pixelX * 8) + next.fractionX) - ((first.pixelX * 8) + first.fractionX));
        }
    }

    @Test
    void impossibleTransformsGetRejected() {
        ShapeOutline shape = createShape(0, 0, 100, 100);
        MaskTransform transform = new MaskTransform();
        assertFalse(transform.round(new double[] {1, 0, 0, 0, 1, 0, 0, 0, -1}, shape, 0.0, 0.0));
        assertFalse(transform.round(new double[] {1, 0, 1.0e12, 0, 1, 0, 0, 0, 1}, shape, 0.0, 0.0));
        assertFalse(transform.round(new double[] {Double.NaN, 0, 0, 0, 1, 0, 0, 0, 1}, shape, 0.0, 0.0));
        assertFalse(transform.round(new double[] {1.0e9, 0, 0, 0, 1, 0, 0, 0, 1}, shape, 0.0, 0.0));
    }

}
