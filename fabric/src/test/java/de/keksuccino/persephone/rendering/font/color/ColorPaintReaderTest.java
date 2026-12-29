package de.keksuccino.persephone.rendering.font.color;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.Arrays;
import java.util.stream.Stream;

import static de.keksuccino.persephone.rendering.font.color.ColorTables.BLUE;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.GLYPH;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.RED;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.SQUARE;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.composite;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.font;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.glyph;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.layers;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.matrix;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.shape;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.simple;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.solid;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.table;
import static de.keksuccino.persephone.rendering.font.color.ColorTables.transform;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorPaintReaderTest {

    private static final byte[] RED_SQUARE = shape(SQUARE, solid(RED));

    private static void assertArea(ColorGlyph glyph, double left, double bottom, double right, double top) {
        assertNotNull(glyph);
        assertEquals(left, glyph.left(), 0.02);
        assertEquals(bottom, glyph.bottom(), 0.02);
        assertEquals(right, glyph.right(), 0.02);
        assertEquals(top, glyph.top(), 0.02);
    }

    /**
     * Where the square from (0, 0) to (100, 100) is after every transformation. Angles are a part of half a rotation, and go against the clock.
     */
    static Stream<Arguments> transformations() {
        return Stream.of(
                Arguments.of(matrix(RED_SQUARE, 2.0, 0.0, 0.0, 0.5, 10.0, -20.0), 10, -20, 210, 30),
                // X of the result comes from Y of the square
                Arguments.of(matrix(RED_SQUARE, 0.0, 2.0, 1.0, 0.0, 0.0, 0.0), 0, 0, 100, 200),
                Arguments.of(transform(14, RED_SQUARE, 30, -40), 30, -40, 130, 60),
                Arguments.of(transform(16, RED_SQUARE, 0.5, 1.5), 0, 0, 50, 150),
                Arguments.of(transform(18, RED_SQUARE, 0.5, 1.5, 100, 100), 50, -50, 100, 100),
                Arguments.of(transform(20, RED_SQUARE, 0.5), 0, 0, 50, 50),
                Arguments.of(transform(22, RED_SQUARE, 0.5, 100, 0), 50, 0, 100, 50),
                Arguments.of(transform(24, RED_SQUARE, 0.5), -100, 0, 0, 100),
                Arguments.of(transform(26, RED_SQUARE, 0.5, 100, 0), 0, -100, 100, 0),
                Arguments.of(transform(28, RED_SQUARE, 0.25, 0.0), -100, 0, 100, 100),
                Arguments.of(transform(30, RED_SQUARE, 0.0, 0.25, 100, 0), 0, -100, 100, 100),
                // Fonts with variations have a second format for everything
                Arguments.of(transform(15, RED_SQUARE, 30, -40), 30, -40, 130, 60),
                Arguments.of(transform(27, RED_SQUARE, 0.5, 100, 0), 0, -100, 100, 0),
                // The inner one comes first
                Arguments.of(transform(14, transform(20, RED_SQUARE, 0.5), 10, 0), 10, 0, 60, 50),
                Arguments.of(transform(20, transform(14, RED_SQUARE, 10, 0), 0.5), 5, 0, 55, 50));
    }

    @ParameterizedTest
    @MethodSource("transformations")
    void movesShapes(byte[] paint, int left, int bottom, int right, int top) {
        assertArea(font(paint).read(GLYPH), left, bottom, right, top);
    }

    @Test
    void combinesTheAreasOfAllParts() {
        byte[] moved = transform(14, RED_SQUARE, 50, 50);
        assertArea(font(layers(0, 2), RED_SQUARE, moved).read(GLYPH), 0, 0, 150, 150);
        assertArea(font(layers(1, 1), RED_SQUARE, moved).read(GLYPH), 50, 50, 150, 150);
        // Only what is inside of both, only the first one, and only the second one
        assertArea(font(composite(5, RED_SQUARE, moved)).read(GLYPH), 50, 50, 100, 100);
        assertArea(font(composite(7, RED_SQUARE, moved)).read(GLYPH), 0, 0, 100, 100);
        assertArea(font(composite(2, RED_SQUARE, moved)).read(GLYPH), 50, 50, 150, 150);
        assertArea(font(shape(SQUARE, moved)).read(GLYPH), 50, 50, 100, 100);
        assertArea(font(RED_SQUARE, new int[]{-10, 20, 60, 300}).read(GLYPH), 0, 20, 60, 100);
        assertArea(simple(SQUARE, RED, SQUARE, BLUE).read(GLYPH), 0, 0, 100, 100);
    }

    @Test
    void knowsWhichGlyphsHaveColors() {
        for (ColorPaintReader reader : new ColorPaintReader[]{font(RED_SQUARE), simple(SQUARE, RED)}) {
            assertTrue(reader.hasGlyphs());
            assertTrue(reader.hasGlyph(GLYPH));
            for (int glyph : new int[]{0, GLYPH - 1, GLYPH + 1, 0xFFFF}) {
                assertFalse(reader.hasGlyph(glyph));
                assertNull(reader.read(glyph));
            }
        }
        assertFalse(simple().hasGlyph(GLYPH));
    }

    @Test
    void emptyGlyphsDrawNothing() {
        // Without a shape, a color would have no end
        for (byte[] paint : new byte[][]{solid(RED), shape(99, solid(RED)), composite(0, RED_SQUARE, RED_SQUARE), layers(0, 1), glyph(99), {0}, {99}, composite(99, RED_SQUARE, RED_SQUARE)}) {
            assertNull(font(paint).read(GLYPH));
        }
        assertArea(font(solid(RED), new int[]{0, 0, 10, 20}).read(GLYPH), 0, 0, 10, 20);
        assertNull(font(RED_SQUARE, new int[]{0, 0, 0, 0}).read(GLYPH));
    }

    /**
     * A few kilobytes can describe things that need gigabytes or minutes. Nothing of it is allowed to happen.
     */
    @Test
    void hostileGlyphsGetLimited() {
        int[] simpleLayers = new int[65_535 * 2];
        for (int i = 0; i < simpleLayers.length; i += 2) simpleLayers[i] = SQUARE;
        assertLimited(simple(simpleLayers).read(GLYPH));
        byte[][] shapes = new byte[255][];
        Arrays.fill(shapes, RED_SQUARE);
        byte[][] groups = new byte[255][];
        Arrays.fill(groups, layers(255, 255));
        assertLimited(font(layers(0, 255), Stream.concat(Arrays.stream(groups), Arrays.stream(shapes)).toArray(byte[][]::new)).read(GLYPH));
        // Every combination needs images of its own
        byte[] nested = RED_SQUARE;
        for (int i = 0; i < 4; i++) nested = composite(3, nested, RED_SQUARE);
        assertNotNull(font(nested).read(GLYPH));
        for (int i = 0; i < 20; i++) nested = composite(3, nested, RED_SQUARE);
        assertNull(font(nested).read(GLYPH));
        byte[][] composites = new byte[200][];
        Arrays.fill(composites, composite(3, RED_SQUARE, RED_SQUARE));
        assertNotNull(font(layers(0, 100), composites).read(GLYPH));
        assertNull(font(layers(0, 200), composites).read(GLYPH));
    }

    private static void assertLimited(ColorGlyph glyph) {
        assertNotNull(glyph);
        assertTrue((glyph.memorySize() > (4 << 20)) && (glyph.memorySize() < (12 << 20)), "memory: " + glyph.memorySize());
    }

    @Test
    void circlesHaveAnEnd() {
        assertNull(font(glyph(GLYPH)).read(GLYPH));
        // All other parts still work
        assertArea(font(layers(0, 2), glyph(GLYPH), RED_SQUARE).read(GLYPH), 0, 0, 100, 100);
        // Every level uses all layers again, so there are far too many ways through them
        byte[][] all = new byte[20][];
        for (int i = 0; i < all.length; i++) all[i] = layers(0, all.length);
        assertNull(font(layers(0, all.length), all).read(GLYPH));
    }

    @Test
    void brokenTablesDrawNothing() {
        byte[] table = table(layers(0, 2), new int[]{0, 0, 50, 50}, transform(14, RED_SQUARE, 30, -40), composite(3, RED_SQUARE, RED_SQUARE));
        for (int length = 34; length < table.length; length++) {
            // The palette follows after the part, so some of them find other numbers there
            ColorPaintReader reader = font(table, length);
            if (reader.hasGlyphs() && reader.hasGlyph(GLYPH)) reader.read(GLYPH);
        }
        for (int i = 34; i < table.length; i++) {
            for (int change : new int[]{1, 0x80, 0xFF}) {
                byte[] broken = table.clone();
                broken[i] ^= (byte) change;
                font(broken, broken.length).read(GLYPH);
            }
        }
    }

}
