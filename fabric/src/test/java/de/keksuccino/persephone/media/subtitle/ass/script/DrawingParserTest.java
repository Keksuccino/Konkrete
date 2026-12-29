package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrawingParserTest {

    private static AssShape parse(String text) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        return DrawingParser.parse(data, 0, data.length);
    }

    /**
     * All points of the outline and the size of the box.
     */
    private static String describe(String text) {
        AssShape shape = parse(text);
        Outline outline = shape.outline();
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < outline.getPointCount(); i++) result.append(format(outline.getX(i))).append(',').append(format(outline.getY(i))).append(' ');
        return result.append(format(shape.width())).append('x').append(format(shape.height())).toString();
    }

    private static String format(double value) {
        return (value == Math.rint(value)) ? Long.toString((long) value) : Double.toString(value);
    }

    @Test
    void readsLines() {
        assertEquals("0,0 10,0 10,5 0,5 10x5", describe("m 0 0 l 10 0 10 5 0 5"));
        assertEquals("0,0 10,0 10,-5 10x5", describe(" m0 0l10 0 10-5"));
        // A comma ends the command
        assertEquals("0,0 10,0 10x0", describe("m 0 0 l 10 0, 10 5"));
        // Coordinates are multiples of 1/64
        assertEquals("0.015625,0 1.5,-2.25 1.484375x2.25", describe("m .0156 0 l 1.5 -2.25"));
        // A new contour can start with several moves, and only the last one counts
        assertEquals("0,0 1,1 7,7 8,8 9x9", describe("m 0 0 l 1 1 m 9 9 5 5 7 7 l 8 8"));
    }

    @Test
    void countsAllPointsForTheBox() {
        assertEquals("0,0 1,1 100x50", describe("m 100 50 m 0 0 l 1 1"));
        assertEquals("0x0", describe("m 5 5"));
        // Without any point, the calculation overflows
        assertEquals(1.0 / 64.0, parse("").width());
        assertEquals(1.0 / 64.0, parse("x y z").height());
    }

    @Test
    void readsCurves() {
        assertEquals("0,0 1,2 3,4 5,6 7,8 9,10 11,12 11x12", describe("m 0 0 b 1 2 3 4 5 6 7 8 9 10 11 12"));
        // Three points are necessary, the rest is lost
        assertEquals("0,0 9,9 9x9", describe("m 0 0 b 1 2 3 4 l 9 9"));
        assertEquals("0,0 1,1 2,2 3,3 9,9 9x9", describe("m 0 0 b 1 1 2 2 3 3 4 4 l 9 9"));
    }

    @Test
    void readsSplines() {
        assertEquals("6,0 6,2 6,4 6,6 0x18", describe("m 6 -6 s 6 0 6 6 6 12"));
        assertEquals("10,2 12,4 12,8 10,11 12x18", describe("m 0 0 s 12 0 12 12 0 18"));
        String open = describe("m 0 0 s 12 0 12 12 0 12");
        String closed = describe("m 0 0 s 12 0 12 12 0 12 c");
        assertTrue(closed.startsWith(open.substring(0, open.lastIndexOf(' '))));
        assertEquals(4 + (3 * 3), parse("m 0 0 s 12 0 12 12 0 12 c").outline().getPointCount());
        assertEquals(4 + 3, parse("m 0 0 s 12 0 12 12 0 12 p 6 6").outline().getPointCount());
        // Closing works once, and only after a complete spline
        assertEquals(4 + (3 * 3), parse("m 0 0 s 12 0 12 12 0 12 c c").outline().getPointCount());
        assertEquals(0, parse("m 0 0 s 12 0 12 12 c").outline().getPointCount());
        // Nothing to continue
        assertEquals("0x0", describe("m 0 0 p 5 5 6 6"));
    }

    @Test
    void movesWithoutClosing() {
        assertEquals("0,0 5,0 5,5 9x9", describe("m 0 0 l 5 0 n 9 9 l 5 5"));
        // A drawing has to start with m, but it can be a broken one
        assertTrue(parse("n 0 0 l 5 5").outline().isEmpty());
        assertEquals("0,0 5,5 5x5", describe("m n 0 0 l 5 5"));
        assertEquals("0,0 5,5 5x5", describe("l 9 9 m 0 0 l 5 5"));
    }

    @Test
    void rejectsHugeCoordinates() {
        assertEquals("0x0", describe("m 0 0 l 5 5 9000000 0"));
        assertTrue(parse("m 0 0 l 1e300 1e300 5 5").outline().getPointCount() <= 3);
    }

}
