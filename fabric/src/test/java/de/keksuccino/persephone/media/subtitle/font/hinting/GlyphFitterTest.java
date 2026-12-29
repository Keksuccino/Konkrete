package de.keksuccino.persephone.media.subtitle.font.hinting;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs small programs. One unit of the font is 1/64 pixels here, so all numbers have the same unit.
 */
class GlyphFitterTest {

    /** A square with a size of 10 pixels, with a point in the middle of its upper edge. The last 4 are the phantom points. */
    private static final double[] X = {0, 0, 300, 640, 640, 0, 704, 0, 0};
    private static final double[] Y = {0, 640, 640, 640, 0, 0, 0, 832, -192};
    private static final int[] CONTROL_VALUES = {600, 100};
    /** Function 0 adds 1, and function 1 calls itself forever. */
    private static final int[] FUNCTIONS = {0xB0, 0, 0x2C, 0xB0, 1, 0x60, 0x2D, 0xB0, 1, 0x2C, 0xB0, 1, 0x2B, 0x2D};
    private static final int USE_X = 0x01;
    private static final int USE_Y = 0x00;

    private double[] x;
    private double[] y;

    private static FontTable code(int... bytes) {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) data[i] = (byte) bytes[i];
        return new FontTable(data);
    }

    private static FontTable words(int... values) {
        int[] bytes = new int[values.length * 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = values[i / 2] >> ((i % 2 == 0) ? 8 : 0) & 0xFF;
        return code(bytes);
    }

    private static GlyphFitter create(int[] functions, int... preparation) {
        // The limits: 4 points in the twilight zone, 4 numbers in the storage, no functions (some fonts lie about them) and 8 numbers on the stack
        return GlyphFitter.create(words(0, 1, 5, 0, 0, 0, 0, 2, 4, 4, 0, 0, 8, 0, 0, 0), words(CONTROL_VALUES), code(functions), code(preparation), 1 << 16, 256);
    }

    private boolean fit(GlyphFitter fitter, int... program) {
        assertNotNull(fitter);
        this.x = X.clone();
        this.y = Y.clone();
        fitter.startGlyph();
        return fitter.fit(this.x, this.y, new boolean[X.length], 0, X.length, new int[] {5}, 0, 1, code(program), false);
    }

    /**
     * X or Y of the 5 points after running a program.
     */
    private double[] move(int axis, int... program) {
        int[] complete = new int[program.length + 1];
        complete[0] = axis;
        System.arraycopy(program, 0, complete, 1, program.length);
        assertTrue(this.fit(create(FUNCTIONS), complete));
        return Arrays.copyOf((axis == USE_X) ? this.x : this.y, 5);
    }

    /**
     * The number that a program leaves on the stack. It gets visible by moving point 0 by it.
     */
    private double calculate(GlyphFitter fitter, int... program) {
        int[] complete = Arrays.copyOf(program, program.length + 5);
        System.arraycopy(new int[] {0xB0, 0, 0x23, USE_X, 0x38}, 0, complete, program.length, 5);
        assertTrue(this.fit(fitter, complete));
        return this.x[0];
    }

    private double calculate(int... program) {
        return this.calculate(create(FUNCTIONS), program);
    }

    @Test
    void movesPoints() {
        // SHPIX moves two points by 100, and then IUP takes the point between them and the others along
        assertArrayEquals(new double[] {0, 0, 300, 740, 740}, this.move(USE_X, 0xB3, 3, 4, 100, 2, 0x17, 0x38));
        assertArrayEquals(new double[] {0, 0, 347, 740, 740}, this.move(USE_X, 0xB4, 0, 3, 4, 100, 2, 0x17, 0x38, 0x2E, 0x31));
        // MDAP rounds a position: 300 is closer to 5 than to 4 pixels
        assertArrayEquals(new double[] {0, 0, 320, 640, 640}, this.move(USE_X, 0xB0, 2, 0x2F));
        // MIAP takes a control value and rounds it, but only if it's close to the original position
        assertArrayEquals(new double[] {0, 0, 300, 576, 640}, this.move(USE_X, 0xB1, 3, 0, 0x3F));
        assertArrayEquals(new double[] {0, 0, 320, 640, 640}, this.move(USE_X, 0xB1, 2, 0, 0x3F));
        // MSIRP sets the distance to the reference point, and MDRP brings back the original one
        assertArrayEquals(new double[] {50, 0, 300, 70, 640}, this.move(USE_X, 0xB4, 3, 20, 0, 50, 0, 0x10, 0x38, 0x3A));
        assertArrayEquals(new double[] {50, 0, 300, 690, 640}, this.move(USE_X, 0xB3, 3, 0, 50, 0, 0x10, 0x38, 0xC0));
        // MIRP takes the distance from a control value, but not less than the minimum distance of a pixel
        assertArrayEquals(new double[] {0, 100, 300, 640, 640}, this.move(USE_X, 0xB2, 1, 1, 0, 0x10, 0xE0));
        assertArrayEquals(new double[] {0, 64, 300, 640, 640}, this.move(USE_X, 0xB1, 1, 0, 0x10, 0xC8));
        // Control values have no direction, so the point stays on its side of the reference point
        assertArrayEquals(new double[] {0, 0, 540, 640, 640}, this.move(USE_X, 0xB2, 2, 1, 3, 0x10, 0xE0));
        // IP keeps the relation between two points
        assertArrayEquals(new double[] {0, 0, 347, 740, 640}, this.move(USE_X, 0xB4, 2, 3, 0, 3, 100, 0x38, 0x11, 0x12, 0x39));
        // The same instructions along the other axis
        assertArrayEquals(new double[] {0, 640, 740, 640, 0}, this.move(USE_Y, 0xB1, 2, 100, 0x38));
    }

    @Test
    void movesPointsAlongOtherDirections() {
        // The freedom vector goes from point 0 to point 3, so SHPIX moves along the diagonal
        assertTrue(this.fit(create(FUNCTIONS), 0xB3, 1, 100, 0, 3, 0x08, 0x38));
        assertEquals(71, Math.abs(this.x[1]), 1);
        assertEquals(71, Math.abs(this.y[1] - 640), 1);
        // The lines between the corners meet in the middle
        assertTrue(this.fit(create(FUNCTIONS), 0xB4, 2, 0, 3, 1, 4, 0x0F));
        assertEquals(320, this.x[2]);
        assertEquals(320, this.y[2]);
        // Moving along X can't change a distance along Y
        assertTrue(this.fit(create(FUNCTIONS), 0x02, 0x05, 0xB1, 1, 100, 0x48));
        assertArrayEquals(X, this.x);
    }

    @Test
    void calculatesAndJumps() {
        assertEquals(7, this.calculate(0xB1, 3, 4, 0x60));
        assertEquals(-1, this.calculate(0xB1, 3, 4, 0x61));
        // Numbers have 6 bits behind the point: 3 * 2 and 3 / 2
        assertEquals(6 * 64, this.calculate(0xB1, 192, 128, 0x63));
        assertEquals(96, this.calculate(0xB1, 192, 128, 0x62));
        assertEquals(-300, this.calculate(0xB8, 0xFE, 0xD4));
        // The third number from the top, and the size of the text
        assertEquals(1, this.calculate(0xB3, 1, 2, 3, 3, 0x26));
        assertEquals(256, this.calculate(0x4B));
        // MD measures from the point at the top of the stack to the one below it
        assertEquals(640, this.calculate(USE_X, 0xB1, 3, 0, 0x49));
        assertEquals(-340, this.calculate(USE_X, 0xB1, 2, 3, 0x4A));
        // Both sides of a condition, with another condition inside of the skipped one
        assertEquals(5, this.calculate(0xB0, 1, 0x58, 0xB0, 5, 0x1B, 0xB0, 6, 0x59));
        assertEquals(6, this.calculate(0xB0, 0, 0x58, 0xB0, 1, 0x58, 0x1B, 0x59, 0xB0, 5, 0x1B, 0xB0, 6, 0x59));
        // The jump skips an instruction that pushes 9
        assertEquals(8, this.calculate(0xB1, 8, 3, 0x1C, 0xB0, 9));
        // Calling function 0 once and 20 times
        assertEquals(11, this.calculate(0xB1, 10, 0, 0x2B));
        assertEquals(30, this.calculate(0xB2, 10, 20, 0, 0x2A));
    }

    @Test
    void everyGlyphStartsWithTheSameState() {
        // The font writes 7 into its storage. A glyph changes that, a control value and a point of the twilight zone
        GlyphFitter fitter = create(FUNCTIONS, 0xB1, 2, 7, 0x42);
        assertEquals(7, this.calculate(fitter, 0xB0, 2, 0x43));
        assertEquals(9, this.calculate(fitter, 0xB1, 2, 9, 0x42, 0xB1, 1, 50, 0x44, USE_X, 0xB2, 1, 1, 0, 0x16, 0x3E, 0xB0, 1, 0x16, 0xB0, 2, 0x43));
        assertEquals(7, this.calculate(fitter, 0xB0, 2, 0x43));
        assertEquals(100, this.calculate(fitter, 0xB0, 1, 0x45));
        assertEquals(0, this.calculate(fitter, USE_X, 0xB1, 1, 0, 0x16, 0x46, 0xB0, 1, 0x16));
    }

    @Test
    void ignoresWrongIndexes() {
        // Moves points and uses control values and numbers in the storage that don't exist, with an empty stack at the end
        assertTrue(this.fit(create(FUNCTIONS), USE_X, 0xB1, 200, 100, 0x38, 0xB1, 200, 0, 0x3F, 0xB0, 200, 0x43, 0xB0, 200, 0x45, 0x42, 0x44, 0xB0, 200, 0x35, 0x39, 0xE0, 0x21));
        assertArrayEquals(X, this.x);
        assertArrayEquals(Y, this.y);
    }

    @Test
    void stopsBrokenPrograms() {
        GlyphFitter fitter = create(FUNCTIONS);
        // An unknown instruction and an unknown function, and a glyph that wants to define one
        assertFalse(this.fit(fitter, 0x28));
        assertFalse(this.fit(fitter, 0xB0, 30, 0x2B));
        assertFalse(this.fit(fitter, 0xB0, 0, 0x2C, 0x2D));
        // A division by 0, and a function that never stops calling itself
        assertFalse(this.fit(fitter, 0xB1, 1, 0, 0x62));
        assertFalse(this.fit(fitter, 0xB0, 1, 0x2B));
        // Pushes a number and jumps back, until the stack is full
        assertFalse(this.fit(fitter, 0xB0, 1, 0xB8, 0xFF, 0xFB, 0x1C));
        assertFalse(fitter.isExhausted());
        // Nothing of that stays
        assertArrayEquals(X, this.x);
        assertTrue(this.fit(fitter));
    }

    @Test
    void stopsEndlessPrograms() {
        GlyphFitter fitter = create(FUNCTIONS);
        assertFalse(this.fit(fitter, 0xB8, 0xFF, 0xFD, 0x1C));
        assertTrue(fitter.isExhausted());
        // As many calls as possible of a function that does nothing
        fitter = create(new int[] {0xB0, 0, 0x2C, 0x2D});
        assertFalse(this.fit(fitter, 0xB8, 0x7F, 0xFF, 0x20, 0x63, 0xB0, 0, 0x2A));
        assertTrue(fitter.isExhausted());
    }

    @Test
    void refusesFontsWithoutUsablePrograms() {
        assertNull(create(new int[] {0x28}));
        assertNull(create(FUNCTIONS, 0xB8, 0xFF, 0xFD, 0x1C));
        // INSTCTRL turns off the instructions of the glyphs
        assertNull(create(FUNCTIONS, 0xB1, 1, 1, 0x8E));
    }

}
