package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventPlacementTest {

    @ParameterizedTest
    @CsvSource({"1, 300, 150", "2, 250, 150", "3, 200, 150", "4, 300, 175", "5, 250, 175", "6, 200, 175", "7, 300, 200", "8, 250, 200", "9, 200, 200"})
    void alignmentDecidesWhichPointIsAtThePosition(int alignment, int left, int top) {
        Box box = new AssScene().event("{\\an" + alignment + "\\pos(300,200)}" + BOX).render(0).getBox();
        assertEquals(new Box(left, top, left + 100, top + 50), box);
    }

    @ParameterizedTest
    @CsvSource({"1, 20, 290", "2, 270, 290", "3, 520, 290", "4, 20, 155", "5, 270, 155", "6, 520, 155", "7, 20, 20", "8, 270, 20", "9, 520, 20"})
    void dialogueKeepsTheMarginsOfItsStyle(int alignment, int left, int top) {
        Box box = new AssScene().style("Margins", 1, 0, 0, alignment, 20).event(0, 0, 1000, "Margins", "", BOX).render(0).getBox();
        assertEquals(new Box(left, top, left + 100, top + 50), box);
    }

    @Test
    void theLastStyleDecidesAboutTheMargins() {
        Box box = new AssScene().style("Margins", 1, 0, 0, 3, 100).event("HHH{\\rMargins}H").render(0).getBox();
        // But the alignment is still the one of the event
        assertTrue((box.left() >= 100) && (box.left() < 110));
        assertTrue((box.top() >= 100) && (box.top() < 120));
    }

    @Test
    void everythingGrowsWithTheScreen() {
        AssScene scene = new AssScene().event("{\\pos(100,40)}" + BOX);
        assertEquals(new Box(300, 120, 600, 270), scene.render(0, new SubtitleCanvas(1920, 1080, 640, 360)).getBox());
    }

    @Test
    void onlyDrawingsGetStretchedWithTheScript() {
        // Twice as wide as the script. The second one is also twice as wide as the video in its file, so everything has to get stretched together with it.
        SubtitleCanvas wideVideo = new SubtitleCanvas(1280, 360, 1280, 360);
        SubtitleCanvas stretchedVideo = new SubtitleCanvas(1280, 360, 640, 360);
        AssScene drawing = new AssScene().event("{\\an5\\pos(320,180)}" + BOX);
        assertEquals(new Box(540, 155, 740, 205), drawing.render(0, wideVideo).getBox());
        assertEquals(new Box(540, 155, 740, 205), drawing.render(0, stretchedVideo).getBox());

        AssScene text = new AssScene().event("{\\an5\\pos(320,180)}HHH");
        int width = text.render(0).getBox().width();
        assertEquals(width, text.render(0, wideVideo).getBox().width(), 1.0);
        assertEquals(width * 2, text.render(0, stretchedVideo).getBox().width(), 2.0);
    }

    @Test
    void onlyDialogueUsesTheBarsAroundTheVideo() {
        // 60 pixels at the top and the bottom that don't belong to the video
        SubtitleCanvas bars = new SubtitleCanvas(640, 480, 0, 60, 640, 360, 640, 360, false);
        AssScene dialogue = new AssScene().style("Bottom", 1, 0, 0, 2, 0).event(0, 0, 1000, "Bottom", "", "HHH");
        AssScene sign = new AssScene().event("{\\an2\\pos(320,360)}HHH");
        assertTrue(dialogue.render(0, bars).getBox().bottom() > 440);
        assertTrue(sign.render(0, bars).getBox().bottom() < 420);

        // Text in the middle is in the middle of the screen, not of the video
        SubtitleCanvas bottomBar = new SubtitleCanvas(640, 480, 0, 0, 640, 360, 640, 360, false);
        Box middle = new AssScene().style("Middle", 1, 0, 0, 5, 0).event(0, 0, 1000, "Middle", "", "HHH").render(0, bottomBar).getBox();
        assertEquals(240, (middle.top() + middle.bottom()) / 2.0, 5.0);

        AssRenderer renderer = dialogue.createRenderer();
        renderer.setUsesBars(false);
        assertTrue(AssScene.Frame.of(renderer, 0, bars).getBox().bottom() < 420);
    }

    @Test
    void dialogueStaysVisibleWhenTheVideoIsCutOff() {
        // The video is twice as large as the screen
        SubtitleCanvas zoomed = new SubtitleCanvas(640, 360, -320, -180, 1280, 720, 640, 360, false);
        AssScene scene = new AssScene().style("Bottom", 1, 0, 0, 2, 10).event(0, 0, 1000, "Bottom", "", "HHH");
        assertEquals(scene.render(0).getBox(), scene.render(0, zoomed).getBox());
        // Signs move and grow together with the video
        assertEquals(new Box(80, 20, 280, 120), new AssScene().event("{\\pos(200,100)}" + BOX).render(0, zoomed).getBox());
    }

    @Test
    void bannersMoveOverTheScreen() {
        // 10 milliseconds per unit
        AssScene left = new AssScene().event(0, 0, 10000, "Default", "Banner;10", BOX);
        assertEquals(new Box(540, 0, 640, 50), left.render(1000).getBox());
        assertEquals(new Box(340, 0, 440, 50), left.render(3000).getBox());
        AssScene right = new AssScene().event(0, 0, 10000, "Default", "Banner;10;1", BOX);
        assertEquals(new Box(0, 0, 50, 50), right.render(500).getBox());
        assertEquals(new Box(200, 0, 300, 50), right.render(3000).getBox());
        // The alignment only counts for the lines among each other
        AssScene lines = new AssScene().event(0, 0, 10000, "Default", "Banner;10", "{\\an8}" + BOX + "\\N" + BOX.replace("100", "60"));
        assertEquals(new Box(340, 0, 440, 100), lines.render(3000).getBox());
        assertEquals(new Box(360, 50, 420, 100), lines.render(3000).getBoxBetween(50, 100));
    }

    @Test
    void scrollingTextIsOnlyVisibleInItsArea() {
        AssScene up = new AssScene().event(0, 0, 10000, "Default", "Scroll up;100;200;10", BOX);
        assertEquals(new Box(0, 180, 100, 200), up.render(200).getBox());
        assertEquals(new Box(0, 120, 100, 170), up.render(800).getBox());
        assertEquals(new Box(0, 100, 100, 130), up.render(1200).getBox());
        AssScene down = new AssScene().event(0, 0, 10000, "Default", "Scroll down;100;200;10", BOX);
        assertEquals(new Box(0, 100, 100, 120), down.render(200).getBox());
    }

}
