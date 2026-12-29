package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.ass.script.AssParser;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static de.keksuccino.persephone.media.subtitle.ass.AssScene.SCREEN;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssRendererTest {

    private static final long MILLI = 1000000L;

    @Test
    void eventsAreVisibleFromTheirStartToTheirEnd() {
        AssRenderer renderer = new AssScene().event(0, 1000, 2000, BOX).createRenderer();
        assertTrue(renderer.render(999 * MILLI, SCREEN).isEmpty());
        assertEquals(1, renderer.render(1000 * MILLI, SCREEN).size());
        assertEquals(1, renderer.render(1999 * MILLI, SCREEN).size());
        assertTrue(renderer.render(2000 * MILLI, SCREEN).isEmpty());
        // Half a millisecond counts for the next one
        assertEquals(1, renderer.render(1000 * MILLI - 400000, SCREEN).size());
    }

    @Test
    void unchangedImagesAreTheSameObjects() {
        AssRenderer renderer = new AssScene().event(0, 0, 5000, "{\\pos(10,10)}" + BOX).event(0, 0, 5000, "{\\move(10,300,400,300)}" + BOX).event(0, 2000, 5000, "{\\pos(500,10)}" + BOX).createRenderer();
        SubtitleImage still = find(renderer.render(0, SCREEN), 10, 10);
        for (int time = 100; time < 4000; time += 100) assertSame(still, find(renderer.render(time * MILLI, SCREEN), 10, 10));

        AssRenderer calm = new AssScene().event(0, 0, 5000, "{\\fad(500,500)}Text").createRenderer();
        assertNotSame(calm.render(100 * MILLI, SCREEN), calm.render(200 * MILLI, SCREEN));
        assertSame(calm.render(600 * MILLI, SCREEN), calm.render(4400 * MILLI, SCREEN));
    }

    private static SubtitleImage find(List<SubtitleImage> images, int x, int y) {
        for (SubtitleImage image : images) {
            if ((x >= image.x()) && (y >= image.y()) && (x < (image.x() + image.width())) && (y < (image.y() + image.height()))) return image;
        }
        throw new AssertionError("Nothing at " + x + ", " + y);
    }

    /**
     * Everything that gets reused between frames must not change the result.
     */
    @Test
    void framesDoNotDependOnTheOnesBefore() {
        AssScene scene = new AssScene().style("Style", 1, 3, 4, 5, 10)
                .event(0, 0, 4000, "Style", "", "{\\fad(1000,1000)}Fading {\\1a&H60&}text")
                .event(0, 500, 4000, "Style", "", "{\\an7\\move(10,10,300,30)\\t(\\frz90)}Moving")
                .event(1, 0, 4000, "Style", "", "{\\pos(500,100)\\t(500,2000,\\fscx200\\c&H0000FF&\\blur5)}Growing")
                .event(1, 1000, 3000, "Style", "", "{\\an1\\pos(20,340)\\kf100}Kara{\\k50}oke{\\t(1500,1900,\\1c&H808080&)}!")
                .event(2, 0, 4000, "Style", "", "{\\an3\\pos(600,300)\\t(0,3000,\\fsp10\\bord9\\shad0)}Wide");
        AssRenderer renderer = scene.createRenderer();
        for (long time = 0; time < 4000; time += 230) {
            Frame continued = Frame.of(renderer, time, SCREEN);
            assertArrayEquals(scene.render(time).pixels(), continued.pixels(), "At " + time);
        }
        // Also when going back
        assertArrayEquals(scene.render(700).pixels(), Frame.of(renderer, 700, SCREEN).pixels());
    }

    /**
     * Every value that can get animated has to be in the right comparison of {@link TextStyle}, otherwise it would stay like it was in the first frame.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\\bord9", "\\xbord9", "\\ybord9", "\\shad9", "\\xshad9", "\\yshad9", "\\blur9", "\\be9", "\\fs90", "\\fs+9", "\\fscx300", "\\fscy300", "\\fsp30", "\\frx60", "\\fry60", "\\frz60", "\\fax1", "\\fay1", "\\c&H0&", "\\2c&H0&", "\\3c&H0&", "\\4c&H0&", "\\1a&HFF&", "\\2a&HFF&", "\\3a&HFF&", "\\4a&HFF&", "\\alpha&HFF&", "\\clip(300,300,640,360)", "\\iclip(300,300,640,360)"})
    void everyAnimationChangesTheNextFrame(String tag) {
        AssScene scene = new AssScene().style("Style", 1, 2, 3, 7, 50).event(0, 0, 10000, "Style", "", "{\\t(" + tag + ")\\k300}HH{\\k300}H");
        AssRenderer renderer = scene.createRenderer();
        Frame before = Frame.of(renderer, 1000, SCREEN);
        Frame after = Frame.of(renderer, 2500, SCREEN);
        assertFalse(Arrays.equals(before.pixels(), after.pixels()));
        assertArrayEquals(scene.render(2500).pixels(), after.pixels());
    }

    /**
     * Masks that are larger than the screen only have the visible part, so moving one needs a new mask.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "\\bord10\\blur2"})
    void hugeShapesCanMove(String tags) {
        AssScene scene = new AssScene().event("{\\move(-3800,-1000,-3400,-1000)\\fscx4000\\fscy8000" + tags + "}" + BOX);
        AssRenderer renderer = scene.createRenderer();
        assertEquals(new Box(0, 0, 200, 360), Frame.of(renderer, 0, SCREEN).getBox(AssScene.WHITE));
        assertEquals(new Box(0, 0, 400, 360), Frame.of(renderer, 5000, SCREEN).getBox(AssScene.WHITE));
    }

    @Test
    void otherScreensGetOtherImages() {
        AssRenderer renderer = new AssScene().event("{\\pos(100,100)}" + BOX).createRenderer();
        SubtitleCanvas large = new SubtitleCanvas(1280, 720, 640, 360);
        assertEquals(new Box(100, 100, 200, 150), Frame.of(renderer, 0, SCREEN).getBox());
        assertEquals(new Box(200, 200, 400, 300), Frame.of(renderer, 0, large).getBox());
        assertEquals(new Box(100, 100, 200, 150), Frame.of(renderer, 0, SCREEN).getBox());
        assertTrue(renderer.render(0, new SubtitleCanvas(0, 0, 640, 360)).isEmpty());
        assertTrue(renderer.render(0, new SubtitleCanvas(640, 360, 0, 0, 0, 0, 640, 360, false)).isEmpty());
    }

    /**
     * The masks get made before collisions move an event, so they must not leave out what seems to be outside.
     */
    @Test
    void collisionsCanMoveEventsIntoTheScreen() {
        AssScene scene = new AssScene().style("Above", 1, 0, 0, 8, -200);
        scene.event(0, 0, 1000, "Above", "", (BOX + "\\N").repeat(5) + BOX).event(0, 0, 1000, "Above", "", BOX.replace("100", "60"));
        Frame frame = scene.render(0);
        // The first event ends at 100, and the second one was far above the screen
        assertEquals(new Box(270, 0, 370, 150), frame.getBox());
        assertEquals(60, frame.getBoxBetween(100, 150).width());
    }

    /**
     * A text that moves over the edge must keep the distances between its letters, no matter which of them are visible.
     */
    @Test
    void lettersOutsideOfTheScreenDoNotChangeTheOthers() {
        AssScene scene = new AssScene().event("{\\pos(-65.3,100.3)\\frz7}Several letters");
        Frame partly = scene.render(0);
        Frame complete = scene.render(0, new SubtitleCanvas(840, 360, 200, 0, 640, 360, 640, 360, false));
        for (int y = 0; y < 360; y++) {
            for (int x = 0; x < 640; x++) assertEquals(complete.get(x + 200, y), partly.get(x, y));
        }
    }

    @Test
    void tellsWhenSomethingChanges() {
        AssRenderer renderer = new AssScene().event(0, 1000, 5000, "{\\t(3000,3500,\\fs80)}Text").event(0, 6000, 7000, "Text").createRenderer();
        for (boolean rendered : new boolean[] {false, true}) {
            long[] times = {0, 5500, 6500, 8000};
            long[] ends = {1000, 6000, 7000, Long.MAX_VALUE};
            for (int i = 0; i < times.length; i++) {
                if (rendered) renderer.render(times[i] * MILLI, SCREEN);
                long expected = (ends[i] == Long.MAX_VALUE) ? Long.MAX_VALUE : ((ends[i] * MILLI) - (MILLI / 2));
                assertEquals(expected, renderer.getUnchangedUntil(times[i] * MILLI));
            }
        }
        // The animation didn't start yet, then it runs, and then it's over
        renderer.render(1500 * MILLI, SCREEN);
        assertEquals((4000 * MILLI) - (MILLI / 2), renderer.getUnchangedUntil(1500 * MILLI));
        renderer.render(4200 * MILLI, SCREEN);
        assertEquals(4200 * MILLI, renderer.getUnchangedUntil(4200 * MILLI));
        renderer.render(4600 * MILLI, SCREEN);
        assertEquals((5000 * MILLI) - (MILLI / 2), renderer.getUnchangedUntil(4600 * MILLI));
    }

    @Test
    void packetsCanComeInAnyOrder() {
        String header = "[Script Info]\nScriptType: v4.00+\nPlayResX: 640\nPlayResY: 360\n[V4+ Styles]\nFormat: Name, Fontname, Fontsize, Outline, Shadow, Alignment, MarginL, MarginR, MarginV\nStyle: Default,Noto Sans,40,0,0,7,0,0,0\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n";
        AssRenderer renderer = new AssRenderer(AssParser.parseHeader(header.getBytes(StandardCharsets.UTF_8)), new SubtitleFonts(false));
        assertTrue(renderer.render(0, SCREEN).isEmpty());
        byte[] second = "1,0,Default,,0,0,0,,{\\pos(100,0)}".concat(BOX).getBytes(StandardCharsets.UTF_8);
        byte[] first = "0,0,Default,,0,0,0,,".concat(BOX).getBytes(StandardCharsets.UTF_8);
        renderer.add(second, 0, second.length, 0, 2000 * MILLI);
        assertEquals(new Box(100, 0, 200, 50), Frame.of(renderer, 0, SCREEN).getBox());
        renderer.add(first, 0, first.length, 0, 1000 * MILLI);
        renderer.add(second, 0, second.length, 0, 2000 * MILLI);
        assertEquals(new Box(0, 0, 200, 50), Frame.of(renderer, 0, SCREEN).getBox());
        assertEquals(new Box(100, 0, 200, 50), Frame.of(renderer, 1500, SCREEN).getBox());
    }

    @Test
    void brokenLinesNeverCauseExceptions() {
        String[] tags = {"\\pos(%1$d,%2$d)", "\\move(%1$d,%2$d,%2$d,%1$d)", "\\fs%1$d", "\\fscx%2$d", "\\fscy%1$d", "\\frx%1$d", "\\fry%2$d", "\\frz%1$d", "\\fax%2$d", "\\fay%1$d", "\\bord%1$d", "\\shad%2$d", "\\blur%1$d", "\\be%2$d", "\\clip(%1$d,0,%2$d,300)", "\\iclip(m %1$d 0 l %2$d 0 10 10)", "\\t(%1$d,%2$d,\\fs%1$d", "\\t(\\frx%2$d)", "\\kf%1$d", "\\ko%2$d", "\\p%1$d", "\\pbo%2$d", "\\org(%1$d,%2$d)", "\\an%1$d", "\\q%2$d", "\\fsp%1$d", "\\r", "\\fn@%1$d", "\\fad(%1$d,%2$d)", "\\u1", "\\alpha&H%1$d&", ")", "("};
        String[] texts = {"Text", "\\N", " ", "m 0 0 l %1$d 0 %2$d %1$d", "\u05D0\u05D1", "\u200D", "\u65E5", "m 0 0 b 1 1 %1$d %2$d 3 3 s 1 2 3 4 5 6 c"};
        int[] values = {0, 1, 2, 7, 50, -1, -30, 400, 5000, -5000, 1000000, -2000000000, 2147483647};
        Random random = new Random(5L);
        AssScene scene = new AssScene();
        int count = 600;
        for (int i = 0; i < count; i++) {
            StringBuilder text = new StringBuilder();
            for (int j = random.nextInt(4); j >= 0; j--) {
                text.append('{');
                for (int k = random.nextInt(5); k >= 0; k--) text.append(String.format(tags[random.nextInt(tags.length)], values[random.nextInt(values.length)], values[random.nextInt(values.length)]));
                text.append('}').append(String.format(texts[random.nextInt(texts.length)], values[random.nextInt(values.length)], values[random.nextInt(values.length)]));
            }
            scene.event(random.nextInt(2), i * 10L, (i * 10L) + 30, text.toString());
        }
        AssRenderer renderer = scene.createRenderer();
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            for (int i = 0; i < count; i++) {
                for (SubtitleImage image : renderer.render(((i * 10L) + 5) * MILLI, SCREEN)) {
                    assertTrue((image.x() >= 0) && (image.y() >= 0) && ((image.x() + image.width()) <= 640) && ((image.y() + image.height()) <= 360));
                }
            }
        });
    }

}
