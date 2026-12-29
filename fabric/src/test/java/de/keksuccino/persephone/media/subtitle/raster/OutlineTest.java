package de.keksuccino.persephone.media.subtitle.raster;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutlineTest {

    private static float[] bounds(Outline outline) {
        float[] bounds = new float[4];
        outline.getBounds(bounds);
        return bounds;
    }

    private static Outline square(boolean clockwise) {
        Outline outline = new Outline();
        outline.moveTo(10.0F, 10.0F);
        outline.lineTo(clockwise ? 20.0F : 10.0F, clockwise ? 10.0F : 20.0F);
        outline.lineTo(20.0F, 20.0F);
        outline.lineTo(clockwise ? 10.0F : 20.0F, clockwise ? 20.0F : 10.0F);
        return outline;
    }

    @Test
    void contoursWithoutLinesDontExist() {
        Outline outline = new Outline();
        assertTrue(outline.isEmpty());
        assertFalse(outline.getBounds(new float[4]));
        outline.moveTo(-100.0F, -100.0F);
        outline.moveTo(5.0F, 6.0F);
        assertTrue(outline.isEmpty());
        assertEquals(0, outline.getPointCount());
        outline.quadTo(50.0F, -3.0F, 7.0F, 8.0F);
        outline.moveTo(1000.0F, 1000.0F);
        assertFalse(outline.isEmpty());
        assertEquals(3, outline.getPointCount());
        assertArrayEquals(new float[] {5.0F, -3.0F, 50.0F, 8.0F}, bounds(outline));
        outline.clear();
        assertTrue(outline.isEmpty());
    }

    @Test
    void transformsMoveAllPoints() {
        Outline outline = new Outline();
        outline.add(square(true), 2.0, 0.0, 1.0, 0.0, -1.0, 5.0);
        assertArrayEquals(new float[] {21.0F, -15.0F, 41.0F, -5.0F}, bounds(outline));
        outline.add(square(true));
        assertEquals(8, outline.getPointCount());
        assertArrayEquals(new float[] {10.0F, -15.0F, 41.0F, 20.0F}, bounds(outline));

        // The depth is 2 at the left and 3 at the right. Points behind the viewer don't get infinitely far away.
        outline = square(true);
        outline.transformPerspective(new double[] {1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.1, 0.0, 1.0});
        assertArrayEquals(new float[] {5.0F, 10.0F / 3.0F, 20.0F / 3.0F, 10.0F}, bounds(outline), 0.0001F);
        outline.transformPerspective(new double[] {1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1.0});
        assertArrayEquals(new float[] {50.0F, 100.0F / 3.0F, 200.0F / 3.0F, 100.0F}, bounds(outline), 0.001F);
        outline.round();
        assertArrayEquals(new float[] {50.0F, 33.0F, 67.0F, 100.0F}, bounds(outline));
    }

    @Test
    void emboldenMovesTheOutsideAwayFromTheInside() {
        for (boolean clockwise : new boolean[] {true, false}) {
            Outline outline = square(clockwise);
            assertEquals(clockwise, outline.isClockwise());
            // A closing line to the start doesn't change anything
            outline.lineTo(10.0F, 10.0F);
            outline.embolden(2.0F);
            assertArrayEquals(new float[] {10.0F, 8.0F, 22.0F, 20.0F}, bounds(outline), 0.0001F);
            assertEquals(outline.getX(0), outline.getX(4));
            assertEquals(outline.getY(0), outline.getY(4));
        }

        // Holes get smaller
        Outline outline = new Outline();
        outline.addRectangle(0.0F, 0.0F, 30.0F, 30.0F);
        outline.add(square(false));
        outline.embolden(2.0F);
        assertArrayEquals(new float[] {0.0F, -2.0F, 32.0F, 30.0F}, bounds(outline), 0.0001F);
        assertEquals(12.0F, outline.getX(4), 0.0001F);
        assertEquals(10.0F, outline.getY(4), 0.0001F);
        assertEquals(20.0F, outline.getX(6), 0.0001F);
        assertEquals(18.0F, outline.getY(6), 0.0001F);
    }

}
