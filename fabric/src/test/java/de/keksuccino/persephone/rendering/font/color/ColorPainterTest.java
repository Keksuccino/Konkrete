package de.keksuccino.persephone.rendering.font.color;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.Arrays;
import java.util.stream.Stream;

import static de.keksuccino.persephone.rendering.font.color.ColorTables.BACKDROP;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.BLUE;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.DOT;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.GLYPH;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.RED;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.SOURCE;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.SQUARE;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.composite;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.font;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.gradient;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.layers;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.line;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.shape;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.simple;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.solid;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.sweep;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.transform;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The images have 10x10 pixels here, and every pixel has 10x10 units of the font. So the square fills everything.
 */
class ColorPainterTest {

    private static final int SIZE = 10;
    private static final byte[] LINE = line(ColorLine.Extend.PAD, 0.0, RED, 1.0, BLUE);

    private static int[] paint(ColorPainter painter, ColorPaintReader reader, double scale, int size) {
        ColorGlyph glyph = reader.read(GLYPH);
        assertNotNull(glyph);
        return painter.paint(glyph, scale, 0.0, size, size, size);
    }

    private static int[] paint(byte[] paint, byte[]... layers) {
        return paint(new ColorPainter(), font(paint, layers), 0.1, SIZE);
    }

    private static void assertColor(int alpha, int red, int green, int blue, int color, double tolerance) {
        assertEquals(alpha, color >>> 24, tolerance, "alpha");
        assertEquals(red, (color >> 16) & 0xFF, tolerance, "red");
        assertEquals(green, (color >> 8) & 0xFF, tolerance, "green");
        assertEquals(blue, color & 0xFF, tolerance, "blue");
    }

    @Test
    void stacksLayers() {
        int[] expected = new int[SIZE * SIZE];
        Arrays.fill(expected, 0xFF0000FF);
        assertArrayEquals(expected, paint(new ColorPainter(), simple(SQUARE, RED, SQUARE, BLUE), 0.1, SIZE));
        assertArrayEquals(expected, paint(layers(0, 2), shape(SQUARE, solid(RED)), shape(SQUARE, solid(BLUE))));
        // The color of the text is white, and unknown colors are too
        assertEquals(0xFFFFFFFF, paint(new ColorPainter(), simple(SQUARE, 0xFFFF), 0.1, SIZE)[0]);
        // Half transparent blue on red
        assertColor(255, 127, 0, 128, paint(layers(0, 2), shape(SQUARE, solid(RED)), shape(SQUARE, solid(BLUE, 0.5)))[55], 1.0);
    }

    @Test
    void edgesAreAsTransparentAsTheirPixelsAreEmpty() {
        int[] pixels = paint(shape(SQUARE, transform(14, shape(SQUARE, solid(RED)), 25, -75)));
        // From 25 to 100, and from the bottom up to 25
        assertEquals(0, pixels[(9 * SIZE) + 1]);
        assertColor(128, 255, 0, 0, pixels[(9 * SIZE) + 2], 1.0);
        assertEquals(0xFFFF0000, pixels[(9 * SIZE) + 3]);
        assertColor(128, 255, 0, 0, pixels[(7 * SIZE) + 3], 1.0);
        assertColor(64, 255, 0, 0, pixels[(7 * SIZE) + 2], 1.0);
        assertEquals(0, pixels[(6 * SIZE) + 3]);
    }

    /**
     * Which part of the way from red to blue the color of a pixel is. The center of pixel (7, 7) is at (75, 25) in the font.
     */
    static Stream<Arguments> gradients() {
        byte[] repeated = line(ColorLine.Extend.REPEAT, 0.0, RED, 1.0, BLUE);
        byte[] reflected = line(ColorLine.Extend.REFLECT, 0.0, RED, 1.0, BLUE);
        return Stream.of(
                Arguments.of(gradient(4, LINE, 0, 0, 100, 0, 0, 100), 0.75),
                Arguments.of(gradient(4, LINE, 0, 0, 50, 0, 0, 100), 1.0),
                Arguments.of(gradient(4, repeated, 0, 0, 50, 0, 0, 100), 0.5),
                Arguments.of(gradient(4, repeated, 200, 0, 300, 0, 200, 100), 0.75),
                Arguments.of(gradient(4, reflected, 0, 0, 60, 0, 0, 100), 0.75),
                // The third point rotates the lines of the same color. Here they go from the bottom left to the top right.
                Arguments.of(gradient(4, LINE, 0, 0, 100, 0, 100, 100), 0.5),
                // The first color starts later
                Arguments.of(gradient(4, line(ColorLine.Extend.PAD, 0.5, RED, 1.0, BLUE), 0, 0, 100, 0, 0, 100), 0.5),
                // Two colors at the same place make a hard edge
                Arguments.of(gradient(4, line(ColorLine.Extend.PAD, 0.0, RED, 0.7, RED, 0.7, BLUE, 1.0, BLUE), 0, 0, 100, 0, 0, 100), 1.0),
                Arguments.of(gradient(4, line(ColorLine.Extend.PAD, 1.0, BLUE, 0.0, RED), 0, 0, 100, 0, 0, 100), 0.75),
                // The first one of several colors at the start is for everything in front of it, and the last one for everything behind it
                Arguments.of(gradient(4, line(ColorLine.Extend.PAD, 0.8, BLUE, 0.8, RED, 1.0, RED), 0, 0, 100, 0, 0, 100), 1.0),
                Arguments.of(gradient(4, line(ColorLine.Extend.PAD, 0.7, RED, 0.7, BLUE, 1.0, BLUE), 0, 0, 100, 0, 0, 100), 1.0),
                // A single color is everywhere
                Arguments.of(gradient(4, line(ColorLine.Extend.REPEAT, 0.2, BLUE), 0, 0, 100, 0, 0, 100), 1.0),
                Arguments.of(gradient(6, LINE, 75, 75, 0, 75, 75, 100), 0.5),
                Arguments.of(gradient(6, LINE, 75, 75, 40, 75, 75, 60), 0.5),
                // Two circles that touch each other at the left edge
                Arguments.of(gradient(6, LINE, 0, 25, 0, 50, 25, 50), 0.75),
                // Both circles have the same size, so it's a tube: the circle that comes last has its left edge at the pixel
                Arguments.of(gradient(6, LINE, 0, 25, 50, 200, 25, 50), 0.625),
                Arguments.of(sweep(LINE, 75, 75, 0, 360), 0.75),
                Arguments.of(sweep(LINE, 50, 50, 180, 360), 0.75),
                Arguments.of(sweep(repeated, 50, 50, 0, 90), 0.5));
    }

    @ParameterizedTest
    @MethodSource("gradients")
    void drawsGradients(byte[] gradient, double position) {
        int color = paint(shape(SQUARE, gradient))[(7 * SIZE) + 7];
        assertColor(255, (int) Math.round(255.0 * (1.0 - position)), 0, (int) Math.round(255.0 * position), color, 1.5);
    }

    @Test
    void circlesWithoutARadiusAreInvisible() {
        for (int pixel : paint(shape(SQUARE, gradient(6, LINE, 0, 45, 0, 100, 45, 0)))) assertEquals(0, pixel);
    }

    @Test
    void theAreaOfAGlyphCutsThroughPixels() {
        int[] pixels = paint(new ColorPainter(), font(solid(RED), new int[]{25, 0, 100, 75}), 0.1, SIZE);
        assertEquals(0, pixels[(5 * SIZE) + 1]);
        assertColor(128, 255, 0, 0, pixels[(5 * SIZE) + 2], 1.0);
        assertEquals(0xFFFF0000, pixels[(5 * SIZE) + 3]);
        assertColor(128, 255, 0, 0, pixels[(2 * SIZE) + 5], 1.0);
    }

    @Test
    void transformationsAlsoMoveGradients() {
        byte[] gradient = shape(SQUARE, gradient(4, LINE, 0, 0, 100, 0, 0, 100));
        // Half as large, and rotated against the clock around the center
        int[] pixels = paint(transform(26, transform(22, gradient, 0.5, 50, 50), 0.5, 50, 50));
        assertEquals(0, pixels[(8 * SIZE) + 5]);
        for (int y = 3; y < 7; y++) {
            double position = (((SIZE - y - 0.5) * 10.0) - 25.0) / 50.0;
            assertColor(255, (int) Math.round(255.0 * (1.0 - position)), 0, (int) Math.round(255.0 * position), pixels[(y * SIZE) + 5], 1.5);
        }
    }

    /**
     * The numbers come from Skia, with colors in floating point. They are alpha, red, green and blue, with premultiplied alpha.
     */
    @ParameterizedTest
    @CsvSource({
            "1, 153, 36, 108, 132", "2, 204, 160, 96, 32", "3, 235, 100, 146, 145", "4, 235, 167, 118, 58", "5, 122, 29, 86, 106", "6, 122, 96, 58, 19", "7, 31, 7, 22, 26",
            "8, 82, 64, 38, 13", "9, 204, 93, 125, 118", "10, 153, 103, 79, 46", "11, 112, 71, 60, 39", "12, 255, 196, 204, 164", "13, 235, 173, 163, 147", "14, 235, 153, 141, 72",
            "15, 235, 100, 118, 58", "16, 235, 167, 146, 145", "17, 235, 194, 182, 162", "18, 235, 81, 91, 42", "19, 235, 116, 144, 133", "20, 235, 156, 128, 79", "21, 235, 138, 89, 126",
            "22, 235, 151, 123, 131", "23, 235, 94, 101, 56", "24, 235, 94, 140, 138", "25, 235, 167, 118, 58", "26, 235, 94, 140, 138", "27, 235, 174, 124, 65"
    })
    void blendsColors(int mode, int alpha, int red, int green, int blue) {
        int color = Pixels.premultiply(paint(composite(mode, shape(SQUARE, solid(SOURCE)), shape(SQUARE, solid(BACKDROP))))[55]);
        assertColor(alpha, red, green, blue, color, 2.0);
    }

    @Test
    void blendingOnlyChangesThePartsOfTheComposite() {
        // The composite cuts a hole into its own backdrop, but not into the layer below it
        byte[] hole = composite(8, transform(20, shape(SQUARE, solid(RED)), 0.5), shape(SQUARE, solid(BLUE)));
        int[] pixels = paint(layers(0, 2), shape(SQUARE, solid(RED)), hole);
        assertEquals(0xFFFF0000, pixels[(7 * SIZE) + 2]);
        assertEquals(0xFF0000FF, pixels[(7 * SIZE) + 7]);
        assertEquals(0xFF0000FF, pixels[(2 * SIZE) + 2]);
    }

    /**
     * Shapes that are smaller than a pixel use a faster way.
     */
    @Test
    void tinyShapesCoverAsMuchAsTheyShould() {
        for (int x : new int[]{0, 2, 8, 9}) {
            // The triangle has 8 units in a pixel with 100, and can also be in two of them
            int[] pixels = paint(transform(14, shape(DOT, solid(RED)), x, 1));
            int total = 0;
            for (int pixel : pixels) total += pixel >>> 24;
            assertEquals(255.0 * 0.08, total, 1.5);
        }
    }

    @Test
    void theSamePainterWorksForAllSizes() {
        ColorPaintReader reader = font(composite(13, transform(20, shape(SQUARE, gradient(6, LINE, 50, 50, 0, 50, 50, 50)), 0.7), composite(5, shape(SQUARE, solid(SOURCE)), shape(SQUARE, solid(BACKDROP)))));
        ColorPainter painter = new ColorPainter();
        for (int size : new int[]{10, 40, 3, 25, 41, 10}) assertArrayEquals(paint(new ColorPainter(), reader, size / 100.0, size), paint(painter, reader, size / 100.0, size));
    }

}
