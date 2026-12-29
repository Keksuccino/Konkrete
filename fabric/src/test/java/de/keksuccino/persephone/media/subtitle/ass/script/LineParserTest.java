package de.keksuccino.persephone.media.subtitle.ass.script;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineParserTest {

    private static final AssScript SCRIPT = AssParser.parse("[V4+ Styles]\nStyle: Sign,Arial,20\n".getBytes(StandardCharsets.UTF_8));

    private static AssLine parse(byte[] text) {
        return LineParser.parse(SCRIPT, text, 0, text.length, null);
    }

    private static AssLine parse(String text) {
        return parse(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Writes a line in a way that is easy to compare: text in quotes, tags as their type and values, animated ones in brackets.
     */
    private static String describe(String text) {
        AssLine line = parse(text);
        StringBuilder result = new StringBuilder();
        for (AssItem item : line.getItems()) {
            if (!result.isEmpty()) result.append(' ');
            if (item instanceof AssText part) {
                result.append('"').append(new String(line.getCharacters(), part.start(), part.end() - part.start())).append('"');
            } else if (item instanceof AssDrawing drawing) {
                assertEquals(AssLine.DRAWING, line.getCharacters()[drawing.index()]);
                result.append("DRAWING ").append(format(drawing.scale())).append(' ').append(drawing.baselineOffset()).append(' ').append(format(drawing.shape().width())).append('x').append(format(drawing.shape().height()));
            } else {
                describe((AssTag) item, result);
            }
        }
        return result.toString();
    }

    private static void describe(AssTag tag, StringBuilder result) {
        result.append(tag.getType());
        if (tag.getFontName() != null) result.append(' ').append(tag.getFontName());
        if (tag.getStyle() != null) result.append(' ').append(tag.getStyle().name());
        int count = !tag.hasValue() || (tag.getFontName() != null) || (tag.getStyle() != null) ? 0 : switch (tag.getType()) {
            case POSITION, ORIGIN -> 2;
            case ANIMATION -> 3;
            case CLIP, INVERSE_CLIP -> 4;
            case MOVEMENT -> 6;
            case FADE -> 7;
            default -> 1;
        };
        for (int i = 0; i < count; i++) result.append(' ').append(format(tag.getValue(i)));
        if (tag.getShape() != null) result.append(' ').append(format(tag.getShape().width())).append('x').append(format(tag.getShape().height()));
        if (tag.getType() != AssTagType.ANIMATION) return;
        result.append(" [");
        for (int i = 0; i < tag.getTags().length; i++) {
            if (i > 0) result.append(' ');
            describe(tag.getTags()[i], result);
        }
        result.append(']');
    }

    private static String format(double value) {
        return (value == Math.rint(value)) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.4f", value).replaceAll("0+$", "");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {\\bord2\\xbord-1\\ybord}x                  | BORDER 2 BORDER_X -1 BORDER_Y "x"
            {\\shad1.5\\xshad-2\\yshad0}x               | SHADOW 1.5 SHADOW_X -2 SHADOW_Y 0 "x"
            {\\blur.5\\be1\\be}x                        | BLUR 0.5 EDGE_BLUR 1 EDGE_BLUR "x"
            {\\fs20\\fs+5\\fs-5\\fs +5\\fs(+5)}x        | FONT_SIZE 20 FONT_SIZE_CHANGE 5 FONT_SIZE_CHANGE -5 FONT_SIZE 5 FONT_SIZE_CHANGE 5 "x"
            {\\fscx50\\fscy200\\fsc30\\fsp-3}x          | SCALE_X 0.5 SCALE_Y 2 SCALE_X SCALE_Y SPACING -3 "x"
            {\\fnMy Font \\fn\\fn0\\fn 0\\fn @V}x       | FONT_NAME My Font FONT_NAME FONT_NAME FONT_NAME 0 FONT_NAME @V "x"
            {\\b1\\b0\\b900\\b\\b2\\b-1}x               | WEIGHT 700 WEIGHT 400 WEIGHT 900 WEIGHT WEIGHT WEIGHT "x"
            {\\i1\\i2\\s0\\s\\fe-1}x                    | ITALIC 1 ITALIC STRIKEOUT 0 STRIKEOUT ENCODING -1 "x"
            {\\frx10\\fry-20\\frz370\\fr5\\frz}x        | ROTATION_X 10 ROTATION_Y -20 ROTATION_Z 370 ROTATION_Z 5 ROTATION_Z "x"
            {\\fax.2\\fay-1e-1\\fax}x                   | SHEAR_X 0.2 SHEAR_Y -0.1 SHEAR_X "x"
            {\\c&H0000FF&\\2c255\\3cHFF00\\4c}x         | PRIMARY_COLOR 255 SECONDARY_COLOR 597 BORDER_COLOR 65280 SHADOW_COLOR "x"
            {\\1c&HAA112233&\\c&h11&}x                  | PRIMARY_COLOR 16777215 PRIMARY_COLOR 0 "x"
            {\\alpha&H80&\\1aFF\\3a&&HH10\\4a-1}x       | ALPHA 128 PRIMARY_ALPHA 255 BORDER_ALPHA 16 SHADOW_ALPHA 4294967295 "x"
            {\\rSign\\r\\rsign\\r Sign}x                | RESET Sign RESET RESET RESET "x"
            {\\an8\\an2\\a1}x                           | ALIGNMENT 8 "x"
            {\\a6}x                                     | ALIGNMENT 8 "x"
            {\\a10}x                                    | ALIGNMENT 5 "x"
            {\\a4}x                                     | ALIGNMENT 7 "x"
            {\\an0\\an8}x                               | ALIGNMENT "x"
            {\\pos(1,2,3)\\pos(4.5,-6)\\move(1,2,3,4)}x | POSITION 4.5 -6 "x"
            {\\move(1,2,3,4)\\pos(5,6)}x                | MOVEMENT 1 2 3 4 0 0 "x"
            {\\move(1,2,3,4,900,100)}x                  | MOVEMENT 1 2 3 4 100 900 "x"
            {\\move(1,2,1,2,100,900)}x                  | POSITION 1 2 "x"
            {\\org(1,2)\\org(3,4)\\org(5)}x             | ORIGIN 1 2 "x"
            {\\fad(100,200)\\fade(1,2,3,4,5,6,7)}x      | FADE 255 0 255 -1 100 200 -1 "x"
            {\\fade(100,200)}x                          | FADE 255 0 255 -1 100 200 -1 "x"
            {\\fad(1,2,3,4,5,6,7)}x                     | FADE 1 2 3 4 5 6 7 "x"
            {\\fad(0,0)\\fad(5,5)\\fad(5)}x             | "x"
            {\\clip(1,2.9,3,4)\\iclip(5,6,7,8)}x        | CLIP 1 2 3 4 INVERSE_CLIP 5 6 7 8 "x"
            {\\iclip(2,m 0 0 l 9 9)\\clip(m 1 1)}x      | INVERSE_SHAPE_CLIP 0.5 9x9 "x"
            {\\clip(1,2,3)\\clip()}x                    | "x"
            {\\k50\\kf10.5\\K1\\ko\\kt20}x              | KARAOKE 500 KARAOKE_FILL 105 KARAOKE_FILL 10 KARAOKE_BORDER 1000 KARAOKE_START 200 "x"
            """)
    void compilesTags(String text, String expected) {
        assertEquals(expected, describe(text.replace("\\\\", "\\")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {comment}a{*\\b1 x}b          | "a" WEIGHT 700 "b"
            a{}b{comment}c                | "abc"
            {\\ b1 \\ i1}x                | WEIGHT 700 ITALIC 1 "x"
            {b1\\}x                       | "x"
            {\\b1\\\\i1}x                 | WEIGHT 700 ITALIC 1 "x"
            {\\B1\\unknown\\blah}x        | UNDERLINE 0 WEIGHT 400 "x"
            {\\b1                         | "{\\b1"
            a}b{c                         | "a}b{c"
            {\\fs20(30)5}x                | FONT_SIZE 30 "x"
            {\\fs( 30 \\b1}x              | FONT_SIZE 30 "x"
            {\\pos(1,2\\b1}x              | POSITION 1 2 "x"
            {\\pos(1,2}x                  | POSITION 1 2 "x"
            {\\pos( 1 , ,2 )}x            | POSITION 1 2 "x"
            {\\fs12abc\\fsabc\\fs1,5}x    | FONT_SIZE 12 FONT_SIZE 0 FONT_SIZE 1 "x"
            {\\fs1{\\fs2}x                | FONT_SIZE 1 FONT_SIZE 2 "x"
            """)
    void understandsBrokenTags(String text, String expected) {
        assertEquals(expected.replace("\\\\", "\\"), describe(text.replace("\\\\", "\\")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {\\t(\\fs20\\b1)\\i1}x                | ANIMATION 0 0 1 [FONT_SIZE 20 WEIGHT 700] ITALIC 1 "x"
            {\\t(2,\\fs20)}x                      | ANIMATION 0 0 2 [FONT_SIZE 20] "x"
            {\\t(100,200.9,\\fs20)}x              | ANIMATION 100 200 1 [FONT_SIZE 20] "x"
            {\\t(100,200,.5,\\fs20)}x             | ANIMATION 100 200 0.5 [FONT_SIZE 20] "x"
            {\\t(1,2,3,4,\\fs20)\\i1}x            | ANIMATION 0 0 1 [] ITALIC 1 "x"
            {\\t\\i1}x                            | ANIMATION 0 0 1 [] ITALIC 1 "x"
            {\\t(5,\\fs20\\i1}x{\\b1}y            | ANIMATION 0 0 5 [FONT_SIZE 20 ITALIC 1] "x" WEIGHT 700 "y"
            {\\t(\\clip(1,2,3,4)\\fs20)}x         | ANIMATION 0 0 1 [CLIP 1 2 3 4] FONT_SIZE 20 "x"
            {\\t(\\fs5\\t(1,2,\\fs6)\\fs7)}x      | ANIMATION 0 0 1 [FONT_SIZE 5] ANIMATION 1 2 1 [FONT_SIZE 6] FONT_SIZE 7 "x"
            {\\t(\\fs5\\t9\\fs6)}x                | ANIMATION 0 0 1 [FONT_SIZE 5] ANIMATION 0 0 1 [FONT_SIZE 6] "x"
            {\\t(1,2,\\pos(3,4))}x                | ANIMATION 1 2 1 [POSITION 3 4] "x"
            """)
    void compilesAnimations(String text, String expected) {
        assertEquals(expected, describe(text.replace("\\\\", "\\")));
    }

    @Test
    void resolvesEscapes() {
        assertEquals("\"a\nb c\u00A0d{e}f\\g h\\\"", describe("a\\Nb\\nc\\hd\\{e\\}f\\g\th\\"));
        assertEquals("\"a b\nc d\"", describe("a\\nb{\\q2}\\nc{\\q0}\\nd"));
        // Scrolling text has only one line, so it isn't wrapped either
        byte[] text = "a\\nb".getBytes(StandardCharsets.UTF_8);
        AssLine banner = LineParser.parse(SCRIPT, text, 0, text.length, new AssEffect(AssEffect.Type.BANNER_TO_LEFT, 1, 0, 0));
        assertArrayEquals(new int[] {'a', AssLine.LINE_BREAK, 'b'}, banner.getCharacters());
        assertEquals(2, banner.getWrapStyle());
    }

    @Test
    void findsTheWrapStyle() {
        assertEquals(0, parse("x").getWrapStyle());
        assertEquals(3, parse("{\\q1}x{\\q3}").getWrapStyle());
        assertEquals(0, parse("{\\q1}x{\\q4}").getWrapStyle());
    }

    @Test
    void decodesText() {
        assertArrayEquals(new int[] {0x20AC, 0x1F600, 'x'}, parse("\u20AC\uD83D\uDE00x").getCharacters());
        // Broken bytes are ISO-8859-1, also a character with one byte too many, and an encoded 0 is the end
        assertArrayEquals(new int[] {0xE9, 'a', 0xC3, 0xA9, 0xA9, 0xFFFD}, parse(new byte[] {(byte) 0xE9, 'a', (byte) 0xC3, (byte) 0xA9, (byte) 0xA9, (byte) 0xED, (byte) 0xA0, (byte) 0x80, (byte) 0xC0, (byte) 0x80, 'b'}).getCharacters());
    }

    @Test
    void readsDrawings() {
        assertEquals("\"a\" DRAWING 1 0 10x20 \"b\"", describe("a{\\p1}m 0 0 l 10 0 10 20{\\p0}b"));
        assertEquals("DRAWING 0.25 -7 10x20 WEIGHT 700 DRAWING 0.25 -7 5x0", describe("{\\pbo-7.9\\p3}m 0 0 l 10 0 10 20{\\b1}m 0 0 l 5 0"));
        // The power of 2 overflows
        assertEquals("DRAWING 0 0 1x1", describe("{\\p32}m 0 0 l 1 1"));
        // Tags aren't necessary for a new drawing, and a brace that never closes only starts one
        assertEquals("DRAWING 1 0 1x1 DRAWING 1 0 2x2", describe("{\\p1}m 0 0 l 1 1{m 0 0 l 2 2"));
        assertEquals("\"x\"", describe("{\\p-1}x"));
    }

    @Test
    void sharesShapes() {
        AssDrawing first = (AssDrawing) parse("{\\p1}m 0 0 l 3 0 3 3").getItems()[0];
        AssLine line = parse("{\\clip(m 0 0 l 3 0 3 3)\\p2}m 0 0 l 3 0 3 3{}m 0 0 l 3 0 3 4");
        assertSame(first.shape(), ((AssTag) line.getItems()[0]).getShape());
        assertSame(first.shape(), ((AssDrawing) line.getItems()[1]).shape());
        assertNotSame(first.shape(), ((AssDrawing) line.getItems()[2]).shape());
    }

    @Test
    void knowsWhatIsPlaced() {
        for (String text : new String[] {"{\\pos(1,2)}", "x{\\b1\\p0}", "{\\clip", "{\\iclipx}", "{\\org}", "{\\move}"}) assertTrue(parse(text).isPlaced(), text);
        for (String text : new String[] {"x", "\\pos(1,2)", "{\\b1\\an8}", "{\\ pos(1,2)}", "\\{\\pos(1,2)}", "{pos}"}) assertFalse(parse(text).isPlaced(), text);
    }

    @Test
    void knowsWhatIsAnimated() {
        for (String text : new String[] {"{\\t(\\fs20)}", "{\\move(1,2,3,4)}", "{\\fad(1,0)}", "{\\k1}"}) assertTrue(parse(text).isAnimated(), text);
        for (String text : new String[] {"x", "{\\t}", "{\\t(1,2)}", "{\\move(1,2,1,2)}", "{\\fad(0,0)}", "{\\kt1"}) assertFalse(parse(text).isAnimated(), text);
    }

    @Test
    void survivesNestedBrackets() {
        // Every parenthesis and brace would search the rest of the text for its end without a cache
        assertEquals(1 << 20, parse("{\\t(".repeat(1 << 18)).getCharacters().length);
        assertEquals(1, parse("{" + "\\t(1,".repeat(1 << 17) + "}x").getCharacters().length);
    }

}
