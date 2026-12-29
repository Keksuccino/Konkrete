package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.SQUARE;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrueTypeGlyphsTest {

    private static final byte[] NO_GLYPH = new byte[0];
    /** The points of the square, with Y going down. */
    private static final float[] SQUARE_POINTS = {100, 0, 100, -300, 400, -300, 400, 0};

    /**
     * The points of glyph 0.
     */
    private static float[] load(byte[]... glyphs) {
        byte[][] all = {NO_GLYPH, NO_GLYPH, NO_GLYPH, NO_GLYPH};
        System.arraycopy(glyphs, 0, all, 0, glyphs.length);
        // Bearings that fit to the glyphs, so nothing gets moved
        int[] metrics = new int[8];
        for (int i = 0; i < 4; i++) metrics[i * 2 + 1] = new FontTable(all[i]).s16(2);
        return getPoints(new FontBuilder().glyphs(all).table("hmtx", shorts(metrics)).font(), 0);
    }

    private static float[] getPoints(OpenTypeFont font, int glyph) {
        Outline outline = new Outline();
        assertEquals(font.getOutline(glyph, outline), outline.getPointCount() > 0);
        return getPoints(outline);
    }

    static float[] getPoints(Outline outline) {
        float[] points = new float[outline.getPointCount() * 2];
        for (int i = 0; i < points.length; i += 2) {
            // Adding 0 turns the negative zero into the normal one
            points[i] = outline.getX(i / 2) + 0.0F;
            points[i + 1] = outline.getY(i / 2) + 0.0F;
        }
        return points;
    }

    private static float[] transform(float[] points, float scale, float dx, float dy) {
        float[] result = points.clone();
        for (int i = 0; i < result.length; i += 2) {
            result[i] = points[i] * scale + dx;
            result[i + 1] = points[i + 1] * scale + dy;
        }
        return result;
    }

    @Test
    void readsLinesAndRepeatedFlags() {
        assertArrayEquals(SQUARE_POINTS, load(SQUARE));
        // Short distances with their sign in the flags, and coordinates that stay the same
        byte[] compact = concat(shorts(1, 100, 0, 300, 200, 3, 0), bytes(0x37, 0x35, 0x33, 0x15), bytes(100, 200), bytes(0, 200, 200));
        assertArrayEquals(new float[] {100, 0, 100, -200, 300, -200, 300, 0}, load(compact));
        // One flag for all points
        byte[] repeated = concat(shorts(1, 0, 0, 60, 60, 3, 0), bytes(0x37 | 8, 3), bytes(0, 20, 20, 20), bytes(0, 5, 5, 5));
        assertArrayEquals(new float[] {0, 0, 20, -5, 40, -10, 60, -15}, load(repeated));
    }

    @Test
    void addsInvisiblePointsBetweenControlPoints() {
        // A diamond made only of control points, which looks like a circle
        byte[] circle = concat(shorts(1, 0, 0, 200, 200, 3, 0), bytes(0, 0, 0, 0), shorts(100, 100, -100, -100), shorts(0, 100, 100, -100));
        assertArrayEquals(new float[] {50, -50, 100, 0, 150, -50, 200, -100, 150, -150, 100, -200, 50, -150, 0, -100, 50, -50}, load(circle));
        // The first point is a control point and the last one isn't, so the contour starts at the last one
        byte[] half = concat(shorts(1, 0, 0, 200, 100, 2, 0), bytes(0, 1, 1), shorts(100, 100, -200), shorts(100, -100, 0));
        assertArrayEquals(new float[] {0, 0, 100, -100, 200, 0}, load(half));
    }

    @Test
    void skipsContoursWithoutArea() {
        // The square, followed by a contour with two points
        byte[] glyph = concat(shorts(2, 100, 0, 400, 300, 3, 5, 0), bytes(1, 1, 1, 1, 1, 1), shorts(100, 0, 300, 0, 50, 50), shorts(0, 300, 0, -300, 50, 50));
        assertArrayEquals(SQUARE_POINTS, load(glyph));
        assertEquals(0, load(concat(shorts(1, 0, 0, 0, 0, 1, 0), bytes(1, 1), shorts(0, 50, 0, 50))).length);
    }

    @Test
    void placesComponents() {
        // An offset, half the size with an offset as bytes, and the same with an offset that gets scaled too
        assertArrayEquals(transform(SQUARE_POINTS, 1, 50, 20), load(composite(0x3, 50, -20), SQUARE));
        assertArrayEquals(transform(SQUARE_POINTS, 0.5F, 50, 20), load(composite(0x3 | 0x8, 50, -20, 0x2000), SQUARE));
        assertArrayEquals(transform(SQUARE_POINTS, 0.5F, 25, 10), load(composite(0x3 | 0x8 | 0x800, 50, -20, 0x2000), SQUARE));
        assertArrayEquals(transform(SQUARE_POINTS, 1, 50, 20), load(concat(shorts(-1, 100, 0, 0, 0, 0x2, 1), bytes(50, -20)), SQUARE));
        // A rotation by 90 degrees to the left: X becomes Y, and Y becomes negative X
        assertArrayEquals(new float[] {0, -100, -300, -100, -300, -400, 0, -400}, load(composite(0x3 | 0x80, 0, 0, 0, 0x4000, -0x4000, 0), SQUARE));
        // Point 2 of the second part goes to where point 1 of the first part is
        byte[] matching = concat(shorts(-1, 100, 0, 0, 0, 0x23, 1, 0, 0), shorts(0x1, 1, 1, 2));
        float[] points = load(matching, SQUARE);
        assertArrayEquals(transform(SQUARE_POINTS, 1, -300, 0), Arrays.copyOfRange(points, 8, 16));
    }

    /**
     * A glyph made of glyph 1.
     */
    private static byte[] composite(int flags, int... values) {
        return concat(shorts(-1, 100, 0, 0, 0, flags, 1), shorts(values));
    }

    @Test
    void bearingDecidesAboutThePosition() {
        // The square starts at 100 in its outline, but at 130 according to the metrics
        OpenTypeFont font = new FontBuilder().table("hmtx", shorts(500, 0, 600, 130, 700, 0, 800, 0)).font();
        assertArrayEquals(transform(SQUARE_POINTS, 1, 30, 0), getPoints(font, 1));
        int[] box = new int[4];
        assertTrue(font.getBounds(1, box));
        assertArrayEquals(new int[] {130, 0, 430, 300}, box);
    }

    @Test
    void compositesCanTakeTheAdvanceOfAPart() {
        OpenTypeFont font = new FontBuilder().glyphs(composite(0x203, 0, 0), SQUARE, composite(0x3, 0, 0), concat(shorts(-1, 100, 0, 0, 0, 0x203, 0, 0, 0))).font();
        assertArrayEquals(new int[] {600, 600, 700, 600}, new int[] {font.getAdvance(0), font.getAdvance(1), font.getAdvance(2), font.getAdvance(3)});
    }

    @Test
    void brokenGlyphsAreEmpty() {
        // Contains itself, contains a glyph that doesn't exist, contour ends that go backwards, and too short data
        assertEquals(0, load(concat(shorts(-1, 0, 0, 0, 0, 0x3, 0, 0, 0))).length);
        assertEquals(0, load(concat(shorts(-1, 0, 0, 0, 0, 0x3, 99, 0, 0))).length);
        assertEquals(0, load(concat(shorts(2, 0, 0, 0, 0, 3, 1, 0), new byte[40])).length);
        assertEquals(0, load(Arrays.copyOf(SQUARE, SQUARE.length - 6)).length);
        // Glyphs that contain the next one many times would need forever
        byte[] many = shorts(-1, 0, 0, 0, 0);
        byte[] more = shorts(-1, 0, 0, 0, 0);
        for (int i = 0; i < 1000; i++) {
            many = concat(many, shorts((i < 999) ? 0x23 : 0x3, 1, 0, 0));
            more = concat(more, shorts((i < 999) ? 0x23 : 0x3, 2, 0, 0));
        }
        assertEquals(0, load(many, more, SQUARE).length);
    }

    @Test
    void repairsWrongOffsets() {
        // The end of the glyph is behind the end of the table, so everything up to there belongs to it
        FontBuilder builder = new FontBuilder().glyphs(SQUARE).table("loca", shorts(0, 5000, 0, 0, 0)).table("hmtx", shorts(500, 100));
        assertArrayEquals(SQUARE_POINTS, getPoints(builder.font(), 0));
        assertFalse(builder.table("loca", shorts(4000, 5000, 0, 0, 0)).font().getOutline(0, new Outline()));
    }

    @Test
    void repairsWrongGlyphCounts() {
        // Too many glyphs, none at all, and offsets that are complete although the directory says that there are only two of them
        assertEquals(4, new FontBuilder().table("maxp", shorts(1, 0, 50)).font().getGlyphCount());
        assertEquals(4, new FontBuilder().table("maxp", null).font().getGlyphCount());
        byte[] data = new FontBuilder().build();
        int entry = 12;
        while (!new String(data, entry, 4, StandardCharsets.US_ASCII).equals("loca")) entry += 16;
        data[entry + 15] = 4;
        OpenTypeFont font = OpenTypeFont.readAll(FontSource.of("test", data)).get(0);
        assertEquals(4, font.getGlyphCount());
        assertArrayEquals(SQUARE_POINTS, getPoints(font, 1));
    }

}
