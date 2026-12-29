package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static de.keksuccino.persephone.media.subtitle.ass.AssScene.WHITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventDrawerTest {

    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFFFF0000;

    private static Frame renderBox(String tags) {
        return new AssScene().event("{\\pos(100,100)" + tags + "}" + BOX).render(0);
    }

    @Test
    void rectanglesCutEventsOff() {
        assertEquals(new Box(120, 110, 150, 150), renderBox("\\clip(120,110,150,300)").getBox());
        assertTrue(renderBox("\\clip(0,0,50,50)").isEmpty());
        assertTrue(renderBox("\\clip(150,110,120,300)").isEmpty());
    }

    @Test
    void inverseRectanglesCutHoles() {
        Frame frame = renderBox("\\iclip(120,110,150,130)");
        assertEquals(new Box(100, 100, 200, 150), frame.getBox());
        for (int y = 100; y < 150; y++) {
            for (int x = 100; x < 200; x++) {
                boolean hole = (x >= 120) && (x < 150) && (y >= 110) && (y < 130);
                assertEquals(hole ? 0 : WHITE, frame.get(x, y));
            }
        }
    }

    @Test
    void shapesCutEventsOff() {
        String triangle = "m 100 100 l 200 100 200 150";
        Frame inside = renderBox("\\clip(" + triangle + ")");
        assertEquals(WHITE, inside.get(190, 110));
        assertEquals(0, inside.get(110, 140));
        Frame outside = renderBox("\\iclip(" + triangle + ")");
        assertEquals(0, outside.get(190, 110));
        assertEquals(WHITE, outside.get(110, 140));
        // Both together are the complete box, also at the soft edge between them
        for (int x = 100; x < 200; x++) assertEquals(255, inside.getAlpha(x, 125) + outside.getAlpha(x, 125), 2);
        // Nothing is inside of a shape without a size
        assertTrue(renderBox("\\clip(m 0 0)").isEmpty());
        assertEquals(new Box(100, 100, 200, 150), renderBox("\\iclip(m 0 0)").getBox());
        // The scale halves the coordinates
        assertEquals(new Box(100, 100, 150, 120), renderBox("\\clip(2,m 0 0 l 300 0 300 240 0 240)").getBox());
    }

    @Test
    void clipsGrowWithTheScreen() {
        AssScene scene = new AssScene().event("{\\pos(100,100)\\clip(120,110,150,300)}" + BOX);
        assertEquals(new Box(240, 220, 300, 300), scene.render(0, new SubtitleCanvas(1280, 720, 640, 360)).getBox());
        AssScene shape = new AssScene().event("{\\pos(100,100)\\clip(m 120 110 l 150 110 150 300 120 300)}" + BOX);
        assertEquals(new Box(240, 220, 300, 300), shape.render(0, new SubtitleCanvas(1280, 720, 640, 360)).getBox());
    }

    @Test
    void clipsCanBeAnimated() {
        AssScene scene = new AssScene().event("{\\pos(100,100)\\clip(100,100,100,150)\\t(0,1000,\\clip(100,100,200,150))}" + BOX);
        assertEquals(new Box(100, 100, 140, 150), scene.render(400).getBox());
        assertEquals(new Box(100, 100, 200, 150), scene.render(1000).getBox());
    }

    @Test
    void textIsInFrontOfTheBordersNextToIt() {
        // Without that, the border of the second box would cover the right edge of the first one
        Frame frame = new AssScene().style("Border", 1, 10, 0, 7, 50).event(0, 0, 1000, "Border", "", BOX + "{\\c&HFFFFFE&}" + BOX).render(0);
        assertEquals(WHITE, frame.get(149, 75));
        assertEquals(GREEN, frame.get(45, 75));
        assertEquals(new Box(40, 40, 260, 110), frame.getBox());
    }

    @Test
    void boxesBehindAllLinesHaveTheColorOfTheShadow() {
        Frame frame = new AssScene().style("Box", 4, 4, 6, 7, 50).event(0, 0, 1000, "Box", "", BOX + "\\N" + BOX).render(0);
        // 4 for the border and 6 for the shadow at every side
        assertEquals(new Box(40, 40, 160, 160), frame.getBox());
        assertEquals(BLUE, frame.get(41, 41));
        assertEquals(BLUE, frame.get(158, 158));
        assertEquals(GREEN, frame.get(47, 75));
        assertEquals(WHITE, frame.get(100, 75));
        // The box replaces the shadow, so there is no darker place where both are
        Frame transparent = new AssScene().style("Box", 4, 4, 6, 7, 50).event(0, 0, 1000, "Box", "", "{\\4a&H80&}" + BOX).render(0);
        assertEquals(127, transparent.getAlpha(41, 41));
        assertEquals(127, transparent.getAlpha(158, 75));
    }

    @Test
    void oldScriptsGetTheirColorsCorrectedForHdVideos() {
        AssScene scene = new AssScene().event("{\\c&H0000FF&}" + BOX);
        SubtitleCanvas hd = new SubtitleCanvas(640, 360, 0, 0, 640, 360, 640, 360, true);
        assertEquals(0xFF0000FF, scene.render(0).get(50, 25));
        assertEquals(VideoColors.correct(0xFF0000FF), scene.render(0, hd).get(50, 25));
        AssScene modern = new AssScene().header("YCbCr Matrix: TV.709").event("{\\c&H0000FF&}" + BOX);
        assertEquals(0xFF0000FF, modern.render(0, hd).get(50, 25));
    }

}
