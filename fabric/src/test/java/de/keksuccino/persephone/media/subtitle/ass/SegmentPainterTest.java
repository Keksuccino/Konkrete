package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static de.keksuccino.persephone.media.subtitle.ass.AssScene.WHITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SegmentPainterTest {

    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFFFF0000;

    private static Frame renderBox(String tags) {
        return new AssScene().style("Style", 1, 0, 0, 7, 0).event(0, 0, 1000, "Style", "", "{\\pos(100,100)" + tags + "}" + BOX).render(0);
    }

    @Test
    void bordersSurroundTheShape() {
        Frame frame = renderBox("\\bord10");
        assertEquals(new Box(90, 90, 210, 160), frame.getBox());
        assertEquals(new Box(100, 100, 200, 150), frame.getBox(WHITE));
        assertEquals(GREEN, frame.get(95, 125));
        // The corners are round
        assertEquals(0, frame.get(91, 91));
        assertEquals(new Box(80, 95, 220, 155), renderBox("\\xbord20\\ybord5").getBox());
    }

    @Test
    void bordersKeepTheirSizeWhenTheShapeGetsScaled() {
        assertEquals(new Box(90, 90, 310, 160), renderBox("\\bord10\\fscx200").getBox());
        assertEquals(new Box(90, 90, 210, 125), renderBox("\\bord10\\fscy30").getBox());
    }

    @Test
    void unscaledBordersHaveTheSizeOfTheVideo() {
        String script = "{\\pos(100,100)\\bord10\\shad20}" + BOX;
        SubtitleCanvas screen = new SubtitleCanvas(1280, 720, 1280, 720);
        // Twice as large as the script, but as large as the video
        assertEquals(new Box(180, 180, 460, 360), new AssScene().event(script).render(0, screen).getBox());
        assertEquals(new Box(190, 190, 430, 330), new AssScene().header("ScaledBorderAndShadow: no").event(script).render(0, screen).getBox());
        AssScene layout = new AssScene().header("ScaledBorderAndShadow: no").header("LayoutResX: 640").header("LayoutResY: 360").event(script);
        assertEquals(new Box(180, 180, 460, 360), layout.render(0, screen).getBox());
    }

    @Test
    void shadowsAreMovedCopies() {
        Frame frame = renderBox("\\shad20");
        assertEquals(new Box(100, 100, 220, 170), frame.getBox());
        assertEquals(BLUE, frame.get(210, 160));
        assertEquals(new Box(70, 100, 200, 160), renderBox("\\xshad-30\\yshad10").getBox());
        // The border has a shadow too
        assertEquals(new Box(90, 90, 230, 180), renderBox("\\bord10\\shad20").getBox());
    }

    @Test
    void transparentTextDoesNotShowItsBorder() {
        Frame frame = renderBox("\\bord10\\1a&H80&");
        assertEquals(127, frame.getAlpha(150, 125));
        assertEquals(255, frame.getAlpha(95, 125));
        // Invisible text only leaves the border
        assertEquals(0, renderBox("\\bord10\\1a&HFF&").get(150, 125));
        // The shadow is visible through the text, also if there is a border between them
        assertTrue(renderBox("\\shad5\\1a&H80&").getAlpha(150, 125) > 127);
        assertEquals(0xFFFF7F7F, renderBox("\\shad5\\bord10\\1a&H80&").get(150, 125));
        // Without a border, it needs something visible that throws it
        assertTrue(renderBox("\\shad20\\1a&HFF&").isEmpty());
    }

    @Test
    void fadingTextDoesNotShowItsBorder() {
        Frame frame = new AssScene().event("{\\pos(100,100)\\bord10\\fad(1000,0)}" + BOX).render(500);
        assertEquals(128, frame.getAlpha(150, 125));
        assertEquals(128, frame.getAlpha(95, 125));
    }

    @Test
    void blurMakesEdgesSoft() {
        Frame frame = renderBox("\\blur4");
        assertEquals(128, frame.getAlpha(100, 125), 16);
        assertTrue((frame.getAlpha(95, 125) > 16) && (frame.getAlpha(103, 125) < 240));
        assertEquals(255, frame.getAlpha(150, 125));
        // With a border, only its outside gets soft
        Frame border = renderBox("\\bord10\\blur4");
        assertEquals(WHITE, border.get(101, 125));
        assertTrue(border.getAlpha(86, 125) > 16);
        assertTrue(renderBox("\\be2").getAlpha(99, 125) > 32);
    }

    @Test
    void opaqueBoxesHaveTheSizeOfTheGlyphs() {
        Frame frame = new AssScene().style("Box", 3, 5, 0, 7, 50).event(0, 0, 1000, "Box", "", "H H").render(0);
        Box box = frame.getBox();
        // The line is 40 high, and the box has no gap at the space
        assertEquals(45, box.top());
        assertEquals(50, box.height(), 1);
        assertEquals(45, box.left());
        for (int x = box.left() + 1; x < (box.right() - 1); x++) assertEquals(255, frame.getAlpha(x, 48));
    }

    @ParameterizedTest
    @CsvSource({"\\frz90, 275, 130, 325, 230", "\\frz-90, 275, 130, 325, 230", "\\fscx200\\frz90, 275, 80, 325, 280", "\\frx90, 250, 180, 350, 180", "\\org(300;300)\\frz180, 250, 395, 350, 445"})
    void rotationsTurnAroundTheirCenter(String tags, int left, int top, int right, int bottom) {
        Box box = new AssScene().event("{\\an5\\pos(300,180)" + tags.replace(';', ',') + "}" + BOX).render(0, new SubtitleCanvas(640, 480, 0, 0, 640, 360, 640, 360, false)).getBox();
        if ((top == bottom) || (top >= 360)) {
            assertEquals(Box.EMPTY, box);
        } else {
            assertEquals(new Box(left, top, right, bottom), box);
        }
    }

    @Test
    void perspectiveMakesCloseThingsLarger() {
        Frame frame = new AssScene().event("{\\an5\\pos(320,180)\\fscy400\\frx60}" + BOX).render(0);
        Box box = frame.getBox();
        int top = frame.getBoxBetween(box.top(), box.top() + 5).width();
        int bottom = frame.getBoxBetween(box.bottom() - 5, box.bottom()).width();
        // Positive angles turn the top away from the viewer
        assertTrue(bottom > (top + 20));
        assertTrue(box.height() < 150);
    }

    @Test
    void shearingMovesTheBottomToTheSide() {
        // The top edge stays, and every row below it moves by its distance
        Frame frame = renderBox("\\fax1");
        assertEquals(100, frame.getBoxBetween(100, 101).left(), 1);
        assertEquals(149, frame.getBoxBetween(149, 150).left(), 1);
    }

    /**
     * The outline of a border has a limited size, so it has to get less exact for shapes like this one instead of missing completely.
     */
    @Test
    void hugeShapesHaveBordersToo() {
        Frame frame = renderBox("\\bord10\\fscx100000");
        assertEquals(new Box(90, 90, 640, 160), frame.getBox());
        assertEquals(new Box(100, 100, 640, 150), frame.getBox(WHITE));
    }

    @Test
    void hugeShapesOnlyNeedMemoryForTheScreen() {
        Frame frame = new AssScene().event("{\\pos(-10000,-10000)\\fscx100000\\fscy100000\\blur20\\bord10}" + BOX).render(0);
        assertEquals(new Box(0, 0, 640, 360), frame.getBox(WHITE));
    }

}
