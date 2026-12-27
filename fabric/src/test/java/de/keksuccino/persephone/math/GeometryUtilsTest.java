package de.keksuccino.persephone.math;

import org.joml.Vector2d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class GeometryUtilsTest {

    @Test
    void calculatesDistances() {
        assertEquals(5.0D, GeometryUtils.distance(1.0D, 1.0D, 4.0D, 5.0D));
        assertEquals(25.0D, GeometryUtils.distanceSquared(4.0D, 5.0D, 1.0D, 1.0D));
    }

    @Test
    void rotatesClockwiseAroundTheCenter() {
        Vector2d result = new Vector2d();
        assertSame(result, GeometryUtils.rotatePoint(15.0D, 10.0D, 10.0D, 10.0D, 90.0D, result));
        assertEquals(10.0D, result.x, 1.0E-9D);
        assertEquals(15.0D, result.y, 1.0E-9D);
    }

    @ParameterizedTest
    @CsvSource({"10,20,true", "39.9,59.9,true", "40,30,false", "20,60,false", "9.9,30,false", "NaN,30,false"})
    void rectanglesDoNotIncludeTheirRightAndBottomEdge(double x, double y, boolean expected) {
        assertEquals(expected, GeometryUtils.isInRect(x, y, 10.0D, 20.0D, 30.0D, 40.0D));
        for (double degrees : new double[]{0.0D, 360.0D, -720.0D, Double.NaN, Double.POSITIVE_INFINITY}) assertEquals(expected, GeometryUtils.isInRotatedRect(x, y, 10.0D, 20.0D, 30.0D, 40.0D, degrees));
        assertFalse(GeometryUtils.isInRect(x, y, x, y, 0.0D, 0.0D));
    }

    @Test
    void rotatedRectanglesContainTheRotatedPoints() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(42L);
        Vector2d point = new Vector2d();
        for (int i = 0; i < 10_000; i++) {
            double x = random.nextDouble(-50.0D, 100.0D);
            double y = random.nextDouble(-50.0D, 100.0D);
            double degrees = random.nextDouble(-720.0D, 720.0D);
            GeometryUtils.rotatePoint(x, y, 25.0D, 40.0D, degrees, point);
            assertEquals(GeometryUtils.isInRect(x, y, 10.0D, 20.0D, 30.0D, 40.0D), GeometryUtils.isInRotatedRect(point.x, point.y, 10.0D, 20.0D, 30.0D, 40.0D, degrees));
            assertFalse(GeometryUtils.isInRotatedRect(point.x, point.y, 40.0D, 60.0D, -30.0D, -40.0D, degrees));
        }
    }

    @Test
    void circlesIncludeTheirEdge() {
        assertTrue(GeometryUtils.isInCircle(13.0D, 14.0D, 10.0D, 10.0D, 5.0D));
        assertFalse(GeometryUtils.isInCircle(13.1D, 14.0D, 10.0D, 10.0D, 5.0D));
        assertFalse(GeometryUtils.isInCircle(10.0D, 10.0D, 10.0D, 10.0D, -5.0D));
    }

    @ParameterizedTest
    @CsvSource({"5,5,10,10,true", "2,2,1,1,true", "-5,-5,100,100,true", "10,0,5,5,false", "0,-5,5,5,false", "20,20,5,5,false", "5,5,0,5,false", "5,5,-2,5,false"})
    void findsOverlappingRectangles(double x, double y, double width, double height, boolean expected) {
        assertEquals(expected, GeometryUtils.rectsOverlap(0.0D, 0.0D, 10.0D, 10.0D, x, y, width, height));
        assertEquals(expected, GeometryUtils.rectsOverlap(x, y, width, height, 0.0D, 0.0D, 10.0D, 10.0D));
    }

    @Test
    void scalesContentToAreas() {
        assertEquals(0.5D, GeometryUtils.getFitScale(200.0D, 100.0D, 100.0D, 100.0D));
        assertEquals(1.0D, GeometryUtils.getCoverScale(200.0D, 100.0D, 100.0D, 100.0D));
        assertEquals(0.0D, GeometryUtils.getFitScale(0.0D, 100.0D, 100.0D, 100.0D));
        assertEquals(0.0D, GeometryUtils.getCoverScale(200.0D, 0.0D, 100.0D, 100.0D));
        assertEquals(0.0D, GeometryUtils.getFitScale(-200.0D, 100.0D, 100.0D, 100.0D));
        assertEquals(0.0D, GeometryUtils.getFitScale(200.0D, 100.0D, -100.0D, 100.0D));
        assertEquals(0.0D, GeometryUtils.getCoverScale(200.0D, 100.0D, -100.0D, -100.0D));
    }

}
