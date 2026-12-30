package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.vtt.VttScene;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.BLUE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.BOX;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LIME;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LINE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.RED;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.WHITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The text is at the top left corner in all of these tests.
 */
class CuePainterTest {

    private static final String PLACE = "line:0 position:0% align:left";

    private static Frame render(String css, String text) {
        return new VttScene().css(css).cue(PLACE, text).render(0L);
    }

    @Test
    void textIsInABox() {
        Frame frame = render("", "HHH\nH");
        Box box = frame.getBox();
        assertEquals(new Box(0, 0, box.right(), 2 * LINE), box);
        assertEquals(BOX, frame.get(0, 0));
        // The letters stand on the baseline
        assertEquals(38, render("", "HHH").getBox(WHITE).bottom());
        assertEquals(LINE + 38, frame.getBox(WHITE).bottom());
        // The second line has a box of its own
        assertEquals(0, frame.get(box.right() - 1, LINE + 10));
    }

    @Test
    void elementsCoverTheOnesAroundThem() {
        Frame frame = render("::cue { background: red; color: transparent } ::cue(b) { background: lime } ::cue(i) { background: blue }", "xx<b>xx<i>xx</i></b>");
        Box red = frame.getBox(RED);
        Box lime = frame.getBox(LIME);
        Box blue = frame.getBox(BLUE);
        assertEquals(red.right(), lime.left());
        assertEquals(lime.right(), blue.left());
        assertEquals(new Box(blue.left(), 0, blue.right(), LINE), blue);
    }

    @Test
    void hiddenTextKeepsItsSpace() {
        Frame frame = render("::cue(b) { visibility: hidden; background: red } ::cue(i) { visibility: visible }", "<b>HH<i>H</i></b>");
        assertEquals(Box.EMPTY, frame.getBox(RED));
        assertEquals(BOX, frame.get(8, 25));
        assertTrue(frame.getBox(WHITE).left() > 40);
    }

    @Test
    void opacityCountsForTheCompleteElement() {
        Frame frame = render("::cue { background: none } ::cue(b) { opacity: 0.5; color: red; background: lime }", "<b>HHH</b>");
        // The box doesn't shine through the text
        assertEquals(0x80000080, frame.get(6, 25));
        assertEquals(0x80008000, frame.get(0, 2));
        assertTrue(render("::cue { opacity: 0 }", "x").isEmpty());
        // Two of them inside of each other
        assertEquals(64, render("::cue { background: none } ::cue(b, i) { opacity: 0.5 } ::cue(i) { background: lime }", "<b><i>x</i></b>").getAlpha(0, 2), 1);
    }

    @Test
    void shadowsAreBehindTheText() {
        Frame frame = render("::cue { background: none; text-shadow: 100px 5px red, 200px 10px lime }", "HH");
        Box text = frame.getBox(WHITE);
        assertEquals(new Box(text.left() + 100, text.top() + 5, text.right() + 100, text.bottom() + 5), frame.getBox(RED));
        assertEquals(new Box(text.left() + 200, text.top() + 10, text.right() + 200, text.bottom() + 10), frame.getBox(LIME));
        // A blur makes it larger, but nowhere as strong as before
        Frame soft = render("::cue { background: none; color: transparent; text-shadow: 100px 50px 20px red }", "HH");
        assertEquals(Box.EMPTY, soft.getBox(RED));
        Box shadow = soft.getBox(pixel -> (pixel >>> 24) > 2);
        assertTrue((shadow.left() < (text.left() + 90)) && (shadow.right() > (text.right() + 110)));
        assertEquals((text.left() + text.right() + 200) / 2.0, (shadow.left() + shadow.right()) / 2.0, 2.0);
    }

    @ParameterizedTest
    @CsvSource({"underline, 40, 43", "line-through, 24, 27", "underline 6px, 41, 47", "underline double, 40, 48"})
    void linesHaveTheirPlace(String decoration, int top, int bottom) {
        Box box = render("::cue { text-decoration: " + decoration + " red }", "xxxx").getBox(RED);
        assertEquals(top, box.top());
        assertEquals(bottom, box.bottom());
        assertEquals(0, box.left());
        assertEquals(render("", "xxxx").getBox().right(), box.right());
    }

    @Test
    void linesAboveTheTextAreOutsideOfTheBox() {
        Box box = new VttScene().css("::cue { text-decoration: overline red }").cue("line:2 position:0% align:left", "xxxx").render(0L).getBox(RED);
        assertEquals(new Box(0, (2 * LINE) - 3, box.right(), 2 * LINE), box);
    }

    @Test
    void underlinesHaveGapsForLetters() {
        Frame frame = render("::cue { text-decoration: underline red; color: lime }", "xgx");
        int changes = 0;
        for (int x = 1; x < frame.getBox().right(); x++) {
            if ((frame.get(x, 41) == RED) != (frame.get(x - 1, 41) == RED)) changes++;
        }
        assertTrue(changes >= 2);
        // Lines through the text have none
        Frame through = render("::cue { text-decoration: line-through red; color: transparent }", "xgx");
        for (int x = 0; x < through.getBox().right(); x++) assertEquals(RED, through.get(x, 25));
    }

    @Test
    void linesCanHaveManyParts() {
        for (String style : new String[] {"dotted", "dashed", "wavy"}) {
            Frame frame = render("::cue { text-decoration: underline " + style + " red; background: none; color: transparent }", "xxxxxxxx");
            Box box = frame.getBox();
            int row = (box.top() + box.bottom()) / 2;
            int parts = 0;
            for (int x = 1; x < box.right(); x++) {
                if ((frame.getAlpha(x, row) >= 128) && (frame.getAlpha(x - 1, row) < 128)) parts++;
            }
            assertTrue(parts > 5, style);
        }
    }

    @Test
    void outlinesGoAroundAllLines() {
        Frame frame = new VttScene().css("::cue { background: none; color: transparent; outline: 4px solid red }").cue("line:2 position:50% align:center", "xx\nxxxxxx").render(0L);
        Box box = frame.getBox();
        assertEquals((2 * LINE) - 4, box.top());
        assertEquals((4 * LINE) + 4, box.bottom());
        int middle = 640;
        // There is nothing between the two lines
        for (int y = 2 * LINE; y < (4 * LINE); y++) assertEquals(0, frame.get(middle, y));
        assertEquals(RED, frame.get(middle, (2 * LINE) - 1));
        assertEquals(RED, frame.get(middle, 4 * LINE));
        // The second line is wider
        assertEquals(RED, frame.get(box.left() + 10, (3 * LINE) - 2));
        assertEquals(0, frame.get(box.left() + 10, (3 * LINE) + 2));
    }

    @Test
    void gradientsGoOverTheCompleteText() {
        Frame frame = render("::cue { color: transparent; background: linear-gradient(to right, red, blue) }", "xxxx\nxxxx");
        int right = frame.getBox().right();
        assertEquals(0xFF, frame.get(0, 10) & 0xFF, 4);
        assertEquals(0xFF, frame.get(right - 1, 60) >>> 16 & 0xFF, 4);
        // The second line goes on where the first one ends
        assertEquals(frame.get(right - 1, 10) & 0xFF, frame.get(0, 60) & 0xFF, 4);
        Frame vertical = render("::cue { color: transparent; background: linear-gradient(red, transparent) }", "x");
        assertEquals(255, vertical.getAlpha(2, 0), 6);
        assertEquals(0, vertical.getAlpha(2, LINE - 1), 6);
        assertNotEquals(0, vertical.getAlpha(2, 25));
    }

    @Test
    void verticalTextIsTurned() {
        Frame normal = render("::cue { background: none; text-decoration: underline red }", "HHH");
        Frame turned = new VttScene().css("::cue { background: none; text-decoration: underline red }").cue("vertical:lr line:0 position:0% align:left", "HHH").render(0L);
        Box text = normal.getBox(WHITE);
        assertEquals(text.width(), turned.getBox(WHITE).height(), 1);
        assertEquals(text.height(), turned.getBox(WHITE).width(), 1);
        // The line below the text is on the left side then
        assertTrue(turned.getBox(RED).right() <= turned.getBox(WHITE).left());
    }

}
