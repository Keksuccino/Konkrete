package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.srt.SrtParser;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineLayoutTest {

    /** Four words fit into a line. */
    private static final String LONG = "HHHHHH HHHHHH HHHHHH HHHHHH HHHHHH HHHHHH";

    /**
     * The width of the first line of a text at the top left, and of the second one.
     */
    private static int[] getLineWidths(String text) {
        Frame frame = new AssScene().event(text).render(0);
        return new int[] {frame.getBoxBetween(0, 40).width(), frame.getBoxBetween(40, 80).width()};
    }

    @Test
    void longLinesGetWrappedInDifferentWays() {
        int[] balanced = getLineWidths("{\\q0}" + LONG);
        int[] greedy = getLineWidths("{\\q1}" + LONG);
        // Filling every line leaves only a short rest, and balancing moves words down
        assertTrue(greedy[0] > balanced[0]);
        assertTrue(greedy[1] < balanced[1]);
        assertTrue(Math.abs(balanced[0] - balanced[1]) < Math.abs(greedy[0] - greedy[1]));

        Frame unwrapped = new AssScene().event("{\\q2}" + LONG).render(0);
        assertEquals(1, unwrapped.countLines());
        // It continues behind the edge of the screen
        assertTrue(unwrapped.getBox().right() > (AssScene.WIDTH - 20));
    }

    @Test
    void spacesAtTheEndsOfLinesDoNotCount() {
        Box expected = new AssScene().event("{\\an5}HHH\\NHH").render(0).getBox();
        assertEquals(expected, new AssScene().event("{\\an5}  HHH   \\N  HH  ").render(0).getBox());
        // A space that can't be broken is different
        assertTrue(new AssScene().event("{\\an5}HHH\\h\\h\\NHH").render(0).getBox().left() < expected.left());
    }

    @Test
    void emptyLinesHaveHalfTheHeight() {
        int single = new AssScene().event("H\\NH").render(0).getBox().height();
        int empty = new AssScene().event("H\\N\\NH").render(0).getBox().height();
        // A font size is the height of a line
        assertEquals(single + 20, empty);
    }

    @Test
    void theLargestGlyphDecidesAboutTheHeightOfALine() {
        Box box = new AssScene().event("{\\fs20}H{\\fs80}H\\N{\\fs20}H").render(0).getBox();
        Box large = new AssScene().event("{\\fs80}H").render(0).getBox();
        // All letters stand on the same baseline
        assertEquals(large.top(), box.top());
        assertTrue(box.bottom() > 80);
    }

    @Test
    void spacingAndScaleChangeTheWidth() {
        int normal = new AssScene().event("HHHH").render(0).getBox().width();
        assertEquals(normal + 30, new AssScene().event("{\\fsp10}HHHH").render(0).getBox().width(), 1.0);
        assertEquals(normal * 2, new AssScene().event("{\\fscx200}HHHH").render(0).getBox().width(), 1.0);
        assertEquals(new AssScene().event("HHHH").render(0).getBox().height(), new AssScene().event("{\\fscx200}HHHH").render(0).getBox().height());
    }

    @Test
    void verticalShearingContinuesFromLetterToLetter() {
        Box normal = new AssScene().event("{\\pos(100,100)}HHHH").render(0).getBox();
        Box sheared = new AssScene().event("{\\pos(100,100)\\fay0.5}HHHH").render(0).getBox();
        assertEquals(normal.width(), sheared.width());
        assertEquals(normal.height() + (normal.width() / 2.0), sheared.height(), 3.0);
        // Other colors separate the text, and every part starts at the baseline again
        Box parts = new AssScene().event("{\\pos(100,100)\\fay0.5}HH{\\c&HFFFFFE&}HH").render(0).getBox();
        assertEquals(new AssScene().event("{\\pos(100,100)\\fay0.5}HH").render(0).getBox().height(), parts.height(), 1.0);
    }

    @Test
    void alignmentCountsForEveryLine() {
        Frame right = new AssScene().event("{\\an9}HHHH\\NH").render(0);
        assertEquals(right.getBoxBetween(0, 40).right(), right.getBoxBetween(40, 80).right());
        Frame center = new AssScene().event("{\\an8}HHHH\\NH").render(0);
        Box first = center.getBoxBetween(0, 40);
        Box second = center.getBoxBetween(40, 80);
        assertEquals(first.left() + first.right(), second.left() + second.right(), 1.0);
    }

    @Test
    void drawingsStandOnTheBaseline() {
        // The box is 50 units high, so its bottom is where the letters end. The offset moves it down.
        Box letters = new AssScene().event("{\\fs100}H").render(0).getBox();
        Box box = new AssScene().event("{\\fs100\\1a&HFF&}H{\\1a&H00&}" + AssScene.BOX).render(0).getBox();
        assertEquals(letters.bottom(), box.bottom());
        assertEquals(letters.bottom() + 10, new AssScene().event("{\\fs100\\1a&HFF&}H{\\1a&H00&\\pbo10}" + AssScene.BOX).render(0).getBox().bottom());
    }

    @Test
    void textFromRightToLeftGetsReordered() {
        // Hebrew letters, the first one in red. It has to be the rightmost one.
        Frame frame = new AssScene().event("{\\c&H0000FF&}\u05D0{\\c&HFFFFFF&}\u05D1\u05D2").render(0);
        Box red = frame.getBox(0xFF0000FF);
        assertTrue(red.width() > 0);
        // Tags separate the directions of a text with a fixed direction, so here it's the leftmost one
        assertTrue(red.right() <= frame.getBox(AssScene.WHITE).left() + 1);
        Frame same = new AssScene().event("\u05D0\u05D1 \u05D2\u05D3\u05D4").render(0);
        Frame reversed = new AssScene().event("\u202D\u05D4\u05D3\u05D2 \u05D1\u05D0").render(0);
        assertEquals(reversed.getBox(), same.getBox());
    }

    @Test
    void plainTextGetsWrappedWithoutSpaces() {
        byte[] file = ("1\n00:00:00,000 --> 00:00:05,000\n" + "\u65E5\u672C\u8A9E".repeat(20) + "\n").getBytes(StandardCharsets.UTF_8);
        AssRenderer renderer = new AssRenderer(new SrtParser(SubtitleStyle.DEFAULT).parse(file), new SubtitleFonts(false));
        Box box = Frame.of(renderer, 1000, new SubtitleCanvas(640, 360, 640, 360)).getBox();
        assertTrue((box.left() > 0) && (box.right() < 640));
        assertTrue(box.height() > 35);
    }

}
