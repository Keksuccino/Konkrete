package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.SQUARE;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.segments;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrokeFontsTest {

    private static final float[] SQUARE_POINTS = {100, 0, 100, -300, 400, -300, 400, 0};
    /** With the right edge moved by 20 pixels. A pixel is 1000 / 256 units. */
    private static final float[] WIDE_POINTS = {100, 0, 100, -300, 478.125F, -300, 478.125F, 0};
    /** Defines a function that does nothing. */
    private static final byte[] FUNCTIONS = bytes(0xB0, 0, 0x2C, 0x2D);

    /**
     * The square with a program that moves its right edge.
     */
    private static byte[] movingSquare(int pixels) {
        return square(0x01, 0xB1, 3, 2, 0xB8, pixels * 64 >> 8, pixels * 64, 0xB0, 2, 0x17, 0x38);
    }

    private static byte[] square(int... program) {
        return concat(shorts(1, 100, 0, 400, 300, 3, program.length), bytes(program), bytes(1, 1, 1, 1), shorts(100, 0, 300, 0, 0, 300, 0, -300));
    }

    /**
     * A font whose glyphs 1 to 3 are the first Chinese characters.
     */
    private static FontBuilder font(byte[]... glyphs) {
        byte[][] all = {new byte[0], new byte[0], new byte[0], new byte[0]};
        System.arraycopy(glyphs, 0, all, 1, glyphs.length);
        return new FontBuilder().table("fpgm", FUNCTIONS).table("hmtx", shorts(500, 0, 600, 100, 700, 100, 800, 100)).glyphs(all).characters(3, 1, segments(0x4E00, 0x4E00 + glyphs.length - 1, 1 - 0x4E00, 0));
    }

    private static void assertShape(float[] expected, OpenTypeFont font, int glyph) {
        Outline outline = new Outline();
        assertTrue(font.getOutline(glyph, outline));
        assertArrayEquals(expected, TrueTypeGlyphsTest.getPoints(outline), 0.1F);
    }

    @Test
    void usesInstructionsThatPutStrokesTogether() {
        OpenTypeFont font = font(movingSquare(20), SQUARE, SQUARE).font();
        assertShape(WIDE_POINTS, font, 1);
        assertShape(SQUARE_POINTS, font, 2);
    }

    @Test
    void ignoresInstructionsThatOnlyFitToPixels() {
        assertShape(SQUARE_POINTS, font(movingSquare(4), movingSquare(4)).font(), 1);
    }

    @Test
    void ignoresInstructionsOfOtherFonts() {
        // No Chinese characters, and no program of the font
        assertShape(SQUARE_POINTS, font(movingSquare(20)).characters(3, 1, segments('A', 'A', 1 - 'A', 0)).font(), 1);
        assertShape(SQUARE_POINTS, font(movingSquare(20)).table("fpgm", null).font(), 1);
    }

    @Test
    void placesPartsWithInstructions() {
        // Two squares, of which the second one is 400 units further to the right. Then the program of the composite glyph moves the first one up by 20 pixels, with 0x36 for all points of a contour
        byte[] program = bytes(0x00, 0xB1, 0, 0, 0xB8, 5, 0, 0x38, 0x11, 0xB0, 0, 0x35);
        byte[] composite = concat(shorts(-1, 100, 0, 800, 300, 0x23, 1, 0, 0, 0x103, 1, 400, 0, program.length), program);
        assertShape(new float[] {100, -78.125F, 100, -378.125F, 478.125F, -378.125F, 478.125F, -78.125F, 500, 0, 500, -300, 878.125F, -300, 878.125F, 0}, font(movingSquare(20), composite).font(), 2);
    }

    @Test
    void keepsTheShapeIfTheProgramIsBroken() {
        OpenTypeFont font = font(movingSquare(20), square(0x28)).font();
        assertShape(SQUARE_POINTS, font, 2);
        assertShape(WIDE_POINTS, font, 1);
        // Endless programs would slow down everything, so the font loses all of them
        font = font(movingSquare(20), square(0xB8, 0xFF, 0xFD, 0x1C)).font();
        assertShape(SQUARE_POINTS, font, 2);
        assertShape(SQUARE_POINTS, font, 1);
    }

}
