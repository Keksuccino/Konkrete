package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static de.keksuccino.persephone.media.subtitle.ass.AssScene.SCREEN;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Boxes with a height of 50 at the bottom of the screen, whose colors tell which one is where.
 */
class CollisionResolverTest {

    private static final int RED = 0xFF0000FF;
    private static final int GREEN = 0xFF00FF00;
    private static final String RED_BOX = "{\\c&H0000FF&}" + BOX;
    private static final String GREEN_BOX = "{\\c&H00FF00&}" + BOX;

    private static int getTop(Frame frame, int color) {
        return frame.getBox(color).top();
    }

    private static AssScene createScene(int alignment) {
        return new AssScene().style("Style", 1, 0, 0, alignment, 0);
    }

    @Test
    void laterEventsGetStacked() {
        AssScene bottom = createScene(2).event(0, 0, 5000, "Style", "", RED_BOX).event(0, 0, 5000, "Style", "", GREEN_BOX);
        assertEquals(310, getTop(bottom.render(0), RED));
        assertEquals(260, getTop(bottom.render(0), GREEN));
        AssScene top = createScene(8).event(0, 0, 5000, "Style", "", RED_BOX).event(0, 0, 5000, "Style", "", GREEN_BOX);
        assertEquals(0, getTop(top.render(0), RED));
        assertEquals(50, getTop(top.render(0), GREEN));
    }

    @Test
    void eventsStayWhereTheyAreWhileTheyAreVisible() {
        AssRenderer renderer = createScene(2).event(0, 0, 2000, "Style", "", RED_BOX).event(0, 1000, 5000, "Style", "", GREEN_BOX).event(0, 3000, 5000, "Style", "", BOX).createRenderer();
        assertEquals(310, getTop(Frame.of(renderer, 0, SCREEN), RED));
        assertEquals(260, getTop(Frame.of(renderer, 1500, SCREEN), GREEN));
        // The first one is gone, but the second one stays, and the third one takes the free place below it
        Frame frame = Frame.of(renderer, 3500, SCREEN);
        assertEquals(260, getTop(frame, GREEN));
        assertEquals(310, getTop(frame, AssScene.WHITE));
        // After jumping back, everything starts from the beginning
        assertEquals(310, getTop(Frame.of(renderer, 500, SCREEN), RED));
    }

    @Test
    void onlyTheSameLayerCollides() {
        Frame frame = createScene(2).event(1, 0, 5000, "Style", "", GREEN_BOX).event(0, 0, 5000, "Style", "", RED_BOX).render(0);
        // The higher layer covers the lower one, no matter which one comes first in the script
        assertEquals(310, getTop(frame, GREEN));
        assertEquals(Box.EMPTY, frame.getBox(RED));
    }

    @Test
    void eventsNextToEachOtherDoNotCollide() {
        Frame frame = createScene(1).style("Right", 1, 0, 0, 3, 0).event(0, 0, 5000, "Style", "", RED_BOX).event(0, 0, 5000, "Right", "", GREEN_BOX).render(0);
        assertEquals(new Box(0, 310, 100, 360), frame.getBox(RED));
        assertEquals(new Box(540, 310, 640, 360), frame.getBox(GREEN));
    }

    @Test
    void placedAndAnimatedEventsIgnoreAllOthers() {
        for (String tag : new String[] {"\\pos(320,360)", "\\move(320,360,320,360)", "\\t()", "\\org(0,0)"}) {
            Frame frame = createScene(2).event(0, 0, 5000, "Style", "", RED_BOX).event(0, 0, 5000, "Style", "", "{" + tag + "}" + GREEN_BOX).render(0);
            assertEquals(310, getTop(frame, GREEN));
        }
    }

    @Test
    void clipsMoveTogetherWithTheirEvent() {
        Frame frame = createScene(2).event(0, 0, 5000, "Style", "", RED_BOX).event(0, 0, 5000, "Style", "", "{\\clip(0,320,640,360)}" + GREEN_BOX).render(0);
        assertEquals(new Box(270, 270, 370, 310), frame.getBox(GREEN));
    }

}
