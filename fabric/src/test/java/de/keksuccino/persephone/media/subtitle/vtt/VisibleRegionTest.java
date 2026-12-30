package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;

import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.BLUE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LIME;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LINE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.RED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibleRegionTest {

    private static final long MILLI = 1_000_000L;
    /** From 10% to 60% of the width, with the bottom at 90% of the height. */
    private static final String REGION = "id:a width:50% lines:2 regionanchor:0%,100% viewportanchor:10%,90% ";
    private static final String CSS = "::cue-region { background: lime } ::cue { background: none; color: transparent }";

    private static VttScene createScene(String scroll) {
        return new VttScene().css(CSS).region(REGION + scroll).cue(0, 9000, "region:a", "<c.bg_red>one</c>").cue(1000, 9000, "region:a", "<c.bg_blue>two</c>").cue(2000, 9000, "region:a", "three");
    }

    @Test
    void theBoxGrowsFromTheBottom() {
        VttScene scene = createScene("");
        Frame first = scene.render(500L);
        assertEquals(new Box(128, 648 - LINE, 768, 648), first.getBox());
        assertEquals(new Box(first.getBox(RED).left(), 648 - LINE, first.getBox(RED).right(), 648), first.getBox(RED));
        Frame second = scene.render(1500L);
        assertEquals(new Box(128, 648 - (2 * LINE), 768, 648), second.getBox());
        assertEquals(648 - LINE, second.getBox(RED).bottom());
        assertEquals(648, second.getBox(BLUE).bottom());
        // The oldest line has no space anymore
        Frame third = scene.render(2500L);
        assertEquals(new Box(128, 648 - (2 * LINE), 768, 648), third.getBox());
        assertEquals(Box.EMPTY, third.getBox(RED));
        assertEquals(648 - LINE, third.getBox(BLUE).bottom());
    }

    @Test
    void newCuesScrollIn() {
        VttRenderer renderer = createScene("scroll:up").createRenderer();
        // The first one doesn't
        assertEquals(648, VttScene.render(renderer, 0L).getBox(RED).bottom());
        VttScene.render(renderer, 1000L);
        assertTrue(renderer.getUnchangedUntil(1000L * MILLI) <= (1001L * MILLI));
        int last = 648;
        for (long time = 1000L; time < 1433L; time += 50L) {
            Frame frame = VttScene.render(renderer, time);
            Box red = frame.getBox(RED);
            assertTrue(red.bottom() <= last);
            assertEquals(648, frame.getBox().bottom());
            // The second line comes in directly below the first one
            if (red.bottom() < 648) assertEquals(new Box(frame.getBox(BLUE).left(), red.bottom(), frame.getBox(BLUE).right(), 648), frame.getBox(BLUE));
            last = red.bottom();
        }
        assertEquals(648 - LINE, VttScene.render(renderer, 1433L).getBox(RED).bottom());
        assertEquals(2000L * MILLI, renderer.getUnchangedUntil(1433L * MILLI), MILLI);
        renderer.close();
    }

    @Test
    void theAnimationStartsAndEndsSlowly() {
        assertEquals(0.0, VisibleRegion.ease(0.0), 1.0E-5);
        assertEquals(1.0, VisibleRegion.ease(1.0), 1.0E-5);
        // The middle of the curve
        assertEquals(0.5375, VisibleRegion.ease(0.3125), 0.001);
        assertTrue(VisibleRegion.ease(0.05) < 0.05);
        assertTrue((1.0 - VisibleRegion.ease(0.9)) < 0.05);
    }

    @Test
    void otherCuesStayOutsideOfTheBox() {
        Frame frame = new VttScene().css(CSS).region(REGION).cue("region:a", "one\ntwo").cue("line:-2 position:0% align:left size:20%", "<c.bg_red>x</c>").render(0L);
        assertEquals(648 - (2 * LINE), frame.getBox(LIME).top());
        assertTrue(frame.getBox(RED).bottom() <= (648 - (2 * LINE)));
        // Next to the box there is enough space
        assertEquals(720 - LINE, new VttScene().css(CSS).region(REGION).cue("region:a", "one\ntwo").cue("line:-2 position:100% align:right size:20%", "<c.bg_red>x</c>").render(0L).getBox(RED).bottom());
    }

    @Test
    void theOpacityCountsForEverything() {
        Frame frame = new VttScene().css(CSS + " ::cue-region { opacity: 0.5 }").region(REGION).cue("region:a", "<c.bg_red>one</c>").render(0L);
        assertEquals(128, frame.getAlpha(130, 640), 1);
        Box red = frame.getBox(pixel -> (pixel & 0xFFFF) == 0x80);
        assertEquals(LINE, red.height());
    }

}
