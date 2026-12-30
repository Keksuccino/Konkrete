package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.vtt.VttRenderer;
import de.keksuccino.persephone.media.subtitle.vtt.VttScene;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.BLUE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LIME;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LINE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.RED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CuePlacerTest {

    private static final String RED_TEXT = "<c.bg_red>xxxx</c>";
    private static final String LIME_TEXT = "<c.bg_lime>xxxx</c>";
    private static final String BLUE_TEXT = "<c.bg_blue>xxxx</c>";

    @Test
    void newCuesAreAboveTheOldOnes() {
        Frame frame = new VttScene().cue("", RED_TEXT).cue("", LIME_TEXT + "\n" + LIME_TEXT).cue("", BLUE_TEXT).render(0L);
        assertEquals(720, frame.getBox(RED).bottom());
        assertEquals(720 - LINE, frame.getBox(LIME).bottom());
        assertEquals(720 - (3 * LINE), frame.getBox(LIME).top());
        assertEquals(720 - (3 * LINE), frame.getBox(BLUE).bottom());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "3, 147", "13, 637", "-1, 671", "-3, 573", "-14, 34"})
    void linesCountFromBothSides(String line, int top) {
        assertEquals(top, new VttScene().cue("line:" + line, RED_TEXT).render(0L).getBox(RED).top());
    }

    @Test
    void linesOutsideOfTheVideoMoveInside() {
        // There are 14 complete lines
        assertEquals(13 * LINE, new VttScene().cue("line:14", RED_TEXT).render(0L).getBox(RED).top());
        assertEquals(720 - (14 * LINE), new VttScene().cue("line:-500", RED_TEXT).render(0L).getBox(RED).top());
        assertEquals(12 * LINE, new VttScene().cue("line:13", RED_TEXT + "\n" + RED_TEXT).render(0L).getBox(RED).top());
    }

    @Test
    void takesTheNextFreeLine() {
        Frame down = new VttScene().cue("line:2", RED_TEXT).cue("line:2", LIME_TEXT).cue("line:1", BLUE_TEXT + "\n" + BLUE_TEXT).render(0L);
        assertEquals(3 * LINE, down.getBox(LIME).top());
        assertEquals(4 * LINE, down.getBox(BLUE).top());
        // At the end, it goes into the other direction
        Frame up = new VttScene().cue("line:13", RED_TEXT).cue("line:13", LIME_TEXT).render(0L);
        assertEquals(12 * LINE, up.getBox(LIME).top());
        // Cues next to each other don't cover anything
        Frame side = new VttScene().cue("line:2 position:0% size:20% align:left", RED_TEXT).cue("line:2 position:100% size:20% align:right", LIME_TEXT).render(0L);
        assertEquals(side.getBox(RED).top(), side.getBox(LIME).top());
    }

    @Test
    void cuesWithoutSpaceDisappear() {
        assertTrue(new VttScene().cue("", "x\n".repeat(15)).render(0L).isEmpty());
        Frame frame = new VttScene().cue("", (RED_TEXT + "\n").repeat(13)).cue("", LIME_TEXT + "\n" + LIME_TEXT).cue("", BLUE_TEXT).render(0L);
        assertEquals(Box.EMPTY, frame.getBox(LIME));
        assertEquals(720 - (14 * LINE), frame.getBox(BLUE).top());
    }

    @Test
    void cuesKeepTheirPlace() {
        VttRenderer renderer = new VttScene().cue(0, 2000, "", RED_TEXT).cue(1000, 4000, "", LIME_TEXT).cue(3000, 4000, "", BLUE_TEXT).createRenderer();
        VttScene.render(renderer, 0L);
        assertEquals(720 - LINE, VttScene.render(renderer, 1000L).getBox(LIME).bottom());
        assertEquals(720 - LINE, VttScene.render(renderer, 2500L).getBox(LIME).bottom());
        assertEquals(720, VttScene.render(renderer, 3000L).getBox(BLUE).bottom());
        renderer.close();
        // Without the first one before it, there is nothing to stay away from
        assertEquals(720, new VttScene().cue(0, 2000, "", RED_TEXT).cue(1000, 4000, "", LIME_TEXT).render(2500L).getBox(LIME).bottom());
    }

    @ParameterizedTest
    @CsvSource({"50%, 360", "50%#center, 335", "50%#end, 311", "0%, 0", "100%#end, 671"})
    void percentagesAreExact(String line, int top) {
        assertEquals(top, new VttScene().cue("line:" + line.replace('#', ','), RED_TEXT).render(0L).getBox(RED).top(), 1);
    }

    @Test
    void percentagesMoveToTheNearestFreePlace() {
        // The bottom is outside of the video
        assertEquals(720, new VttScene().cue("line:100%", RED_TEXT).render(0L).getBox(RED).bottom());
        Frame frame = new VttScene().cue("line:50%", RED_TEXT).cue("line:51%", LIME_TEXT).cue("line:49%", BLUE_TEXT).render(0L);
        assertEquals(360 + LINE, frame.getBox(LIME).top());
        assertEquals(360, frame.getBox(BLUE).bottom());
        // To the side is shorter than up or down
        Frame side = new VttScene().cue("line:50% position:0%,line-left size:20%", RED_TEXT + "\n" + RED_TEXT).cue("line:50% position:19%,line-left size:20%", LIME_TEXT).render(0L);
        assertEquals(360, side.getBox(LIME).top());
        // If there is no place at all, it stays where it is
        assertEquals(360, new VttScene().cue("line:0%", "x\n".repeat(16)).cue("line:50%", LIME_TEXT).render(0L).getBox(LIME).top());
    }

    @Test
    void verticalLinesStartAtTheirSide() {
        assertEquals(LINE, new VttScene().cue("vertical:rl line:-1", RED_TEXT).render(0L).getBox(RED).right());
        assertEquals(1280, new VttScene().cue("vertical:rl line:0", RED_TEXT).render(0L).getBox(RED).right());
        assertEquals(LINE, new VttScene().cue("vertical:lr line:0", RED_TEXT).render(0L).getBox(RED).right());
        Frame frame = new VttScene().cue("vertical:lr line:0", RED_TEXT).cue("vertical:lr line:0", LIME_TEXT).render(0L);
        assertEquals(LINE, frame.getBox(LIME).left());
        Box vertical = frame.getBox(RED);
        assertEquals(LINE, vertical.width());
        assertEquals(360.0, (vertical.top() + vertical.bottom()) / 2.0, 1.0);
    }

}
