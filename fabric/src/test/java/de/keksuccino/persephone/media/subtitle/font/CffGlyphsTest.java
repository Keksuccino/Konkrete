package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.bytes;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.concat;
import static de.keksuccino.persephone.media.subtitle.font.FontBuilder.shorts;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CffGlyphsTest {

    /** A square from (100, 0) to (400, 300) with Y going down. */
    private static final float[] SQUARE_POINTS = {100, 0, 100, -300, 400, -300, 400, 0};
    private static final String SQUARE = "100 hmoveto 300 vlineto 300 hlineto -300 vlineto endchar";
    private static final String[] OPERATORS = {"", "hstem", "", "vstem", "vmoveto", "rlineto", "hlineto", "vlineto", "rrcurveto", "", "callsubr", "return", "", "", "endchar", "vsindex", "blend", "", "hstemhm", "hintmask", "cntrmask", "rmoveto", "hmoveto", "vstemhm", "rcurveline", "rlinecurve", "vvcurveto", "hhcurveto", "", "callgsubr", "vhcurveto", "hvcurveto"};
    private static final String[] ESCAPED_OPERATORS = {"", "", "", "and", "or", "not", "", "", "", "abs", "add", "sub", "div", "", "neg", "eq", "", "", "drop", "", "put", "get", "ifelse", "random", "mul", "", "sqrt", "dup", "exch", "index", "roll", "", "", "", "hflex", "flex", "hflex1", "flex1"};

    /**
     * Turns a readable program into bytes. "#" stands in front of a single byte, for the masks of hints.
     */
    private static byte[] program(String text) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (String word : text.split(" ")) {
            int operator = Arrays.asList(OPERATORS).indexOf(word);
            int escaped = Arrays.asList(ESCAPED_OPERATORS).indexOf(word);
            if (operator > 0) data.write(operator);
            else if (escaped > 0) data.writeBytes(bytes(12, escaped));
            else if (word.startsWith("#")) data.write(Integer.parseInt(word.substring(1)));
            else data.writeBytes(number(Double.parseDouble(word)));
        }
        return data.toByteArray();
    }

    /**
     * Uses every way of writing a number.
     */
    private static byte[] number(double value) {
        int integer = (int) value;
        if (integer != value) return concat(bytes(255), FontBuilder.ints((int) Math.round(value * 65536.0D)));
        if (integer >= -107 && integer <= 107) return bytes(integer + 139);
        if (integer >= 108 && integer <= 1131) return bytes(247 + (integer - 108 >> 8), integer - 108);
        if (integer >= -1131 && integer <= -108) return bytes(251 + (-integer - 108 >> 8), -integer - 108);
        return concat(bytes(28), shorts(integer));
    }

    private static byte[] index(byte[]... elements) {
        if (elements.length == 0) return shorts(0);
        ByteArrayOutputStream offsets = new ByteArrayOutputStream();
        int offset = 1;
        offsets.writeBytes(shorts(offset));
        for (byte[] element : elements) offsets.writeBytes(shorts(offset += element.length));
        return concat(shorts(elements.length), bytes(2), offsets.toByteArray(), concat(elements));
    }

    /** A number of a DICT that always has the same length, so offsets can get filled in later. */
    private static byte[] integer(int value) {
        return concat(bytes(29), FontBuilder.ints(value));
    }

    /**
     * A table with one font dictionary.
     *
     * @param charset NULL for the standard one.
     */
    private static byte[] table(byte[][] globalSubroutines, byte[][] subroutines, byte[] charset, byte[] topSettings, byte[]... glyphs) {
        byte[] start = concat(bytes(1, 0, 4, 4), index("Test".getBytes(StandardCharsets.US_ASCII)));
        // The offsets in the top dictionary depend on its size, which is always the same
        byte[] top = new byte[topSettings.length + 23];
        byte[] middle = concat(index(), index(globalSubroutines));
        int programs = start.length + index(top).length + middle.length;
        byte[] programIndex = index(glyphs);
        int privateDict = programs + programIndex.length;
        byte[] privateData = concat(integer(6), bytes(19), index(subroutines));
        int charsetStart = (charset == null) ? 0 : privateDict + privateData.length;
        top = concat(topSettings, integer(programs), bytes(17), integer(6), integer(privateDict), bytes(18), integer(charsetStart), bytes(15));
        return concat(start, index(top), middle, programIndex, privateData, (charset == null) ? new byte[0] : charset);
    }

    private static OpenTypeFont font(byte[] table) {
        return new FontBuilder().table("glyf", null).table("loca", null).table("CFF ", table).font();
    }

    /**
     * The points of a glyph with this program.
     */
    private static float[] run(String program) {
        return run(new byte[0][], new byte[0][], program);
    }

    private static float[] run(byte[][] globalSubroutines, byte[][] subroutines, String program) {
        Outline outline = new Outline();
        font(table(globalSubroutines, subroutines, null, new byte[0], program(program))).getOutline(0, outline);
        return TrueTypeGlyphsTest.getPoints(outline);
    }

    @Test
    void readsLines() {
        assertArrayEquals(SQUARE_POINTS, run(SQUARE));
        assertArrayEquals(SQUARE_POINTS, run("0 100 0 rmoveto 0 300 300 0 0 -300 rlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("100 hmoveto 300 300 -300 vlineto endchar"));
        // The closing line is optional, and a line without a length doesn't count
        assertArrayEquals(new float[] {100, 0, 100, -300, 400, -300, 400, 0, 100, 0}, run("100 hmoveto 300 300 -300 -300 vlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("100 hmoveto 0 hlineto 300 300 -300 vlineto endchar"));
        assertEquals(0, run("100 hmoveto 300 hlineto endchar").length);
        assertArrayEquals(new float[] {0.5F, 0, 0.5F, -1.25F, 2000.5F, -1.25F}, run("0.5 hmoveto 1.25 2000 vlineto endchar"));
    }

    @Test
    void readsCurves() {
        float[] curves = {0, 0, 10, -20, 40, -60, 90, -120, 91, -122, 94, -126, 99, -132};
        assertArrayEquals(curves, run("0 hmoveto 10 20 30 40 50 60 1 2 3 4 5 6 rrcurveto endchar"));
        assertArrayEquals(new float[] {0, 0, 10, -20, 40, -60, 90, -120, 97, -128}, run("0 hmoveto 10 20 30 40 50 60 7 8 rcurveline endchar"));
        assertArrayEquals(new float[] {0, 0, 7, -8, 17, -28, 47, -68, 97, -128}, run("0 hmoveto 7 8 10 20 30 40 50 60 rlinecurve endchar"));
        assertArrayEquals(new float[] {0, 0, 5, -10, 25, -40, 25, -80}, run("0 hmoveto 5 10 20 30 40 vvcurveto endchar"));
        assertArrayEquals(new float[] {0, 0, 10, -5, 30, -35, 70, -35}, run("0 hmoveto 5 10 20 30 40 hhcurveto endchar"));
        // They change the direction with every curve, and the last one has an extra number
        assertArrayEquals(new float[] {0, 0, 10, 0, 30, -30, 30, -70, 30, -71, 32, -74, 36, -79}, run("0 hmoveto 10 20 30 40 1 2 3 4 5 hvcurveto endchar"));
        assertArrayEquals(new float[] {0, 0, 0, -10, 20, -40, 60, -40, 61, -40, 63, -43, 68, -47}, run("0 hmoveto 10 20 30 40 1 2 3 4 5 vhcurveto endchar"));
    }

    @Test
    void readsFlatCurves() {
        assertArrayEquals(new float[] {0, 0, 1, -2, 4, -6, 9, -12, 16, -20, 25, -30, 36, -42}, run("0 hmoveto 1 2 3 4 5 6 7 8 9 10 11 12 50 flex endchar"));
        assertArrayEquals(new float[] {0, 0, 1, 0, 3, -3, 7, -3, 12, -3, 18, 0, 25, 0}, run("0 hmoveto 1 2 3 4 5 6 7 hflex endchar"));
        assertArrayEquals(new float[] {0, 0, 1, -2, 4, -6, 9, -6, 15, -6, 22, -14, 31, 0}, run("0 hmoveto 1 2 3 4 5 6 7 8 9 hflex1 endchar"));
        assertArrayEquals(new float[] {0, 0, 10, -2, 40, -6, 90, -12, 160, -20, 250, -30, 261, 0}, run("0 hmoveto 10 2 30 4 50 6 70 8 90 10 11 flex1 endchar"));
    }

    @Test
    void skipsHints() {
        // 9 hints need 2 bytes for the mask, which look like operators here. The vertical ones stand directly in front of the mask
        assertArrayEquals(SQUARE_POINTS, run("77 1 2 3 4 5 6 7 8 hstemhm 1 2 3 4 5 6 7 8 9 10 hintmask #14 #14 " + SQUARE));
        assertArrayEquals(SQUARE_POINTS, run("1 2 hstem 3 4 vstem 100 hmoveto cntrmask #14 300 vlineto 300 hlineto -300 vlineto endchar"));
    }

    @Test
    void calculates() {
        assertArrayEquals(SQUARE_POINTS, run("50 2 mul hmoveto 200 100 add vlineto 600 2 div hlineto 0 300 sub vlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("7 100 exch drop hmoveto -300 abs 300 dup neg vlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("100 5 put 5 get hmoveto 300 -300 300 3 1 roll 3 -1 roll 3 1 roll vlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("100 1 5 5 ifelse hmoveto 300 dup mul sqrt 300 1 index neg vlineto endchar"));
        assertArrayEquals(SQUARE_POINTS, run("99 1 1 and 0 1 or 1 1 eq 0 not mul mul mul add hmoveto 300 300 -300 vlineto endchar"));
    }

    @Test
    void callsSubroutines() {
        byte[][] global = {program("300 vlineto return")};
        // The first number is the one for subroutine 0. Subroutines can call others and end the glyph
        byte[][] local = {program("300 hlineto -107 callgsubr"), program("300 -107 callgsubr endchar")};
        assertArrayEquals(new float[] {100, 0, 100, -300, 400, -300, 400, -600}, run(global, local, "100 hmoveto -107 callgsubr -107 callsubr endchar"));
        assertArrayEquals(new float[] {100, 0, 100, -300, 400, -300}, run(global, local, "100 hmoveto -106 callsubr 500 vlineto endchar"));
    }

    @Test
    void combinesAccentedCharacters() {
        // The base is the letter A and the accent the letter B, moved by (50, 60). Their names are the numbers 34 and 35
        byte[] accented = program("50 60 65 66 endchar");
        byte[] charset = concat(bytes(0), shorts(34, 35));
        OpenTypeFont font = font(table(new byte[0][], new byte[0][], charset, new byte[0], accented, program(SQUARE), program("0 hmoveto 10 10 10 vlineto endchar")));
        Outline outline = new Outline();
        assertTrue(font.getOutline(0, outline));
        float[] points = TrueTypeGlyphsTest.getPoints(outline);
        assertArrayEquals(new float[] {50, -60, 50, -70, 60, -70, 60, -80}, Arrays.copyOf(points, 8));
        assertArrayEquals(SQUARE_POINTS, Arrays.copyOfRange(points, 8, 16));
        // The other two formats of the list of names, where every range has its first name and the number of the following ones
        for (byte[] ranges : new byte[][] {concat(bytes(1), shorts(34), bytes(1)), concat(bytes(2), shorts(34, 1))}) {
            outline.clear();
            assertTrue(font(table(new byte[0][], new byte[0][], ranges, new byte[0], accented, program(SQUARE), program("0 hmoveto 10 10 10 vlineto endchar"))).getOutline(0, outline));
            assertArrayEquals(points, TrueTypeGlyphsTest.getPoints(outline));
        }
    }

    @Test
    void appliesTheMatrix() {
        // Sheared by 0.5 and with half the width: 0.0005 0 0.0005 0.001 0 0
        byte[] matrix = concat(real("0.0005"), bytes(139), real(".0005"), real("1E-3"), bytes(139, 139, 12, 7));
        Outline outline = new Outline();
        assertTrue(font(table(new byte[0][], new byte[0][], null, matrix, program(SQUARE))).getOutline(0, outline));
        assertArrayEquals(new float[] {50, 0, 200, -300, 350, -300, 200, 0}, TrueTypeGlyphsTest.getPoints(outline), 0.01F);
    }

    private static byte[] real(String number) {
        String digits = number.replace("E-", "c").replace('.', 'a') + "f";
        if (digits.length() % 2 != 0) digits += "f";
        byte[] data = new byte[1 + digits.length() / 2];
        data[0] = 30;
        for (int i = 1; i < data.length; i++) data[i] = (byte) Integer.parseInt(digits.substring(i * 2 - 2, i * 2), 16);
        return data;
    }

    @Test
    void readsFontsWithSeveralDictionaries() {
        // Glyph 0 belongs to the first dictionary, glyph 1 to the second one, whose units are half as large and which has an own subroutine
        for (byte[] select : new byte[][] {bytes(0, 0, 1), concat(bytes(3), shorts(2, 0), bytes(0), shorts(1), bytes(1), shorts(2))}) {
            byte[] start = concat(bytes(1, 0, 4, 4), index(bytes('T')));
            byte[] middle = concat(index(), index());
            int topSize = index(new byte[25]).length;
            int programs = start.length + topSize + middle.length;
            byte[] programIndex = index(program(SQUARE), program("100 hmoveto -107 callsubr endchar"));
            int privateStart = programs + programIndex.length;
            byte[] privateData = concat(integer(6), bytes(19), index(program("300 300 -300 vlineto return")));
            byte[] first = concat(real("0.001"), bytes(139, 139), real("0.001"), bytes(139, 139, 12, 7));
            byte[] second = concat(real("0.0005"), bytes(139, 139), real("0.0005"), bytes(139, 139, 12, 7), integer(6), integer(privateStart), bytes(18));
            int dicts = privateStart + privateData.length;
            byte[] dictIndex = index(first, second);
            byte[] top = concat(bytes(139, 139, 139, 12, 30), integer(programs), bytes(17), integer(dicts), bytes(12, 36), integer(dicts + dictIndex.length), bytes(12, 37));
            OpenTypeFont font = font(concat(start, index(top), middle, programIndex, privateData, dictIndex, select));
            Outline outline = new Outline();
            assertTrue(font.getOutline(0, outline));
            assertArrayEquals(SQUARE_POINTS, TrueTypeGlyphsTest.getPoints(outline), 0.01F);
            outline.clear();
            assertTrue(font.getOutline(1, outline));
            assertArrayEquals(new float[] {50, 0, 50, -150, 200, -150, 200, 0}, TrueTypeGlyphsTest.getPoints(outline), 0.01F);
        }
    }

    @Test
    void readsVariableFonts() {
        // Every number that can change has its variations behind it, and an operator that takes them away again. The second list of variations has two per number
        byte[] program = program("100 5 1 blend hmoveto 300 7 1 blend vlineto 1 vsindex 300 -300 1 2 3 4 2 blend hlineto");
        byte[] start = bytes(2, 0, 5, 0, 19);
        byte[] programs = concat(FontBuilder.ints(1), bytes(1, 1, 1 + program.length), program);
        // One dictionary without any settings
        byte[] dicts = concat(FontBuilder.ints(1), bytes(1, 1, 1));
        byte[] store = concat(shorts(0, 1), FontBuilder.ints(0), shorts(2), FontBuilder.ints(16, 24), shorts(0, 0, 1, 0), shorts(0, 0, 2, 0, 1));
        int programStart = start.length + 19 + 4;
        int dictStart = programStart + programs.length;
        byte[] top = concat(integer(programStart), bytes(17), integer(dictStart), bytes(12, 36), integer(dictStart + dicts.length), bytes(24));
        OpenTypeFont font = new FontBuilder().table("glyf", null).table("loca", null).table("CFF2", concat(start, top, FontBuilder.ints(0), programs, dicts, store)).font();
        Outline outline = new Outline();
        assertTrue(font.getOutline(0, outline));
        assertArrayEquals(SQUARE_POINTS, TrueTypeGlyphsTest.getPoints(outline));
        assertFalse(font.isPostScript());
    }

    @Test
    void hugeSubroutinesCountMore() {
        // Nothing behind the return gets executed, but it has to get read for every call
        byte[] huge = Arrays.copyOf(program("return"), 60_000);
        String calls = "-107 callsubr ".repeat(20_000);
        assertEquals(0, run(new byte[0][], new byte[][] {huge}, calls + SQUARE).length);
        assertArrayEquals(SQUARE_POINTS, run(new byte[0][], new byte[][] {program("return")}, calls + SQUARE));
    }

    @Test
    void brokenProgramsEndQuickly() {
        // Subroutines that call each other many times would need forever
        byte[][] local = {program("-107 callsubr ".repeat(200) + "return")};
        assertEquals(0, run(new byte[0][], local, "0 hmoveto -107 callsubr endchar").length);
        assertEquals(0, run("callsubr endchar").length);
        assertEquals(0, run("5 roll drop drop endchar").length);
        // Missing numbers and an unknown operator don't stop the rest
        assertArrayEquals(SQUARE_POINTS, run("vmoveto 1 rlineto 1 2 rrcurveto 3 hvcurveto #9 " + SQUARE));
        assertFalse(font(new byte[] {1, 0, 4, 4}).getOutline(0, new Outline()));
        assertFalse(font(table(new byte[0][], new byte[0][], null, new byte[0], program("endchar"))).getOutline(0, new Outline()));
    }

}
