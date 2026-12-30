package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.srt.ScriptStyles;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntPredicate;

import static de.keksuccino.persephone.media.subtitle.tx3g.TimedTextScene.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Looks at the pixels of whole frames. The colors of frames are 0xAABBGGRR, and the ones of the format are 0xRRGGBBAA.
 */
class TimedTextRendererTest {

    private static final int RED = 0xFF0000FF;
    private static final int GREEN = 0x00FF00FF;
    private static final int BLUE = 0x0000FFFF;
    private static final int BLACK = 0x000000FF;
    private static final TextBox SCREEN_BOX = new TextBox(0, 0, HEIGHT, WIDTH);
    /** A box in the middle of the video. */
    private static final TextRegion MIDDLE = region(170, 100, 300, 160);
    private static final TextBox MIDDLE_BOX = new TextBox(0, 0, 160, 300);

    private static TimedTextScene normal() {
        return new TimedTextScene(WHOLE_VIDEO).entry(0, 1, -1, 0, SCREEN_BOX, 18, WHITE, "Arial");
    }

    private static TimedTextScene placed(int flags, int horizontal, int vertical, int background) {
        return new TimedTextScene(MIDDLE).entry(flags, horizontal, vertical, background, MIDDLE_BOX, 24, WHITE, "Arial");
    }

    private static Box findColor(Frame frame, int color) {
        return frame.getBox(Integer.reverseBytes(color));
    }

    private static int count(Frame frame, IntPredicate filter) {
        int count = 0;
        for (int pixel : frame.pixels()) count += filter.test(pixel) ? 1 : 0;
        return count;
    }

    private static int count(Frame frame, int color) {
        return count(frame, pixel -> pixel == Integer.reverseBytes(color));
    }

    /**
     * Tracks where nobody has chosen anything have to look like SRT subtitles, no matter what the program wrote into them.
     */
    @Test
    void normalSubtitlesOnlyDependOnTheUser() {
        Frame expected = normal().sample("Hello").render(1000L);
        assertTrue(expected.getBox().top() > (HEIGHT * 3 / 4));
        TimedTextScene black = new TimedTextScene(region(0, 0, 0, 0)).entry(0, 1, -1, BLACK, NO_BOX, 16, WHITE, "Arial");
        TimedTextScene strip = new TimedTextScene(region(0, 306, 640, 54)).entry(0, 1, -1, BLACK, new TextBox(0, 0, 54, 640), 40, WHITE, "Sans-Serif");
        TimedTextScene zeros = new TimedTextScene(WHOLE_VIDEO).entry(0, 0, 0, 0, NO_BOX, 0, 0);
        for (TimedTextScene scene : List.of(black, strip, zeros)) assertArrayEquals(expected.pixels(), scene.sample("Hello").render(1000L).pixels());
        assertArrayEquals(expected.pixels(), normal().sample("\n Hello\r\n ").render(1000L).pixels());
    }

    @Test
    void usesTheStyleOfTheUser() {
        Box expected = normal().sample("Hello").render(0L).getBox();
        SubtitleStyle style = SubtitleStyle.DEFAULT;
        SubtitleOptions options = SubtitleOptions.DEFAULT.withStyle(new SubtitleStyle(style.font(), style.size() * 2.0F, style.color(), style.borderColor(), style.border(), style.shadowColor(), style.shadow(), style.margin(), style.bold()));
        assertEquals(expected.height() * 2.0, normal().options(options).sample("Hello").render(0L).getBox().height(), 3.0);
    }

    @Test
    void subtitlesAreVisibleForTheirTime() {
        TimedTextScene scene = normal().sample(0, 0, 1000L, 500L, createSample("a")).sample(0, 0, 1500L, 0L, createSample("b\nb")).sample(0, 0, 3000L, 100L, createSample("c"));
        SubtitleRenderer renderer = scene.createRenderer();
        int[] times = {999, 1000, 1499, 1500, 2999, 3000, 3100};
        int[] lines = {0, 1, 1, 2, 2, 1, 0};
        for (int i = 0; i < times.length; i++) assertEquals(lines[i], Frame.of(renderer.render(times[i] * 1000000L, SCREEN), SCREEN).countLines(), "At " + times[i]);
        renderer.close();
    }

    /**
     * The background and the boxes of highlights are events of their own, and none of them may end the others.
     */
    @Test
    void allPartsOfASubtitleWithoutADurationStayVisible() {
        TimedTextScene scene = placed(0, 1, 1, BLUE).sample(0, 0, 1000L, 0L, createSample("HHH HHH", box("hlit", shorts(0, 3)), box("hclr", ints(RED)))).sample(0, 0, 4000L, 100L, createSample("x"));
        for (int time : new int[] {1000, 3999}) {
            Frame frame = scene.render(time);
            for (int color : new int[] {BLUE, RED, WHITE}) assertTrue(count(frame, color) > 50);
        }
        assertEquals(Box.EMPTY, findColor(scene.render(4000L), RED));
    }

    @Test
    void partsOfTheTextHaveTheirOwnStyle() {
        Frame frame = normal().sample("HHH HHH HHH", styles(style(0, 3, 1, 0, 18, RED), style(8, 11, 1, 1, 36, GREEN))).render(0L);
        Box red = findColor(frame, RED);
        Box white = findColor(frame, WHITE);
        Box green = findColor(frame, GREEN);
        assertTrue((red.right() < white.left()) && (white.right() < green.left()));
        // The size counts compared to the one of the entry
        assertEquals(red.height() * 2.0, green.height(), 2.0);
        assertEquals(red.height(), white.height(), 1.0);
    }

    @Test
    void theColorOfTheEntryCountsIfItWasChosen() {
        for (int color : new int[] {RED, 0xFFFF00FF}) {
            assertTrue(count(new TimedTextScene(WHOLE_VIDEO).entry(0, 1, -1, 0, SCREEN_BOX, 18, color, "Arial").sample("HHH HHH").render(0L), color) > 50);
        }
        // Nobody can read black text without a background, and invisible text makes no sense
        for (int color : new int[] {BLACK, 0xFFFFFF00}) {
            assertTrue(count(new TimedTextScene(WHOLE_VIDEO).entry(0, 1, -1, 0, SCREEN_BOX, 18, color, "Arial").sample("HHH HHH").render(0L), WHITE) > 50);
        }
        // Half transparent, together with the border
        Frame frame = normal().sample("Hello", styles(style(0, 5, 1, 0, 18, 0xFF000080))).render(0L);
        assertFalse(frame.isEmpty());
        assertEquals(0, count(frame, pixel -> (pixel >>> 24) > 200));
    }

    /**
     * Many SRT files have such tags, and some programs copy them into the text.
     */
    @Test
    void understandsTheAlignmentTagOfSrtFiles() {
        Frame plain = normal().sample("Hello").render(0L);
        assertArrayEquals(plain.pixels(), normal().sample("{\\an2}Hello").render(0L).pixels());
        Box top = normal().sample("{\\an8}Hello").render(0L).getBox();
        assertTrue(top.bottom() < (HEIGHT / 4));
        assertEquals(plain.getBox().left(), top.left());
        // All other tags are normal text, and must not change anything
        assertEquals(plain.countLines(), normal().sample("{\\b1}Hel\\Nlo{\\r").render(0L).countLines());
    }

    @Test
    void placedTextIsInsideOfItsBox() {
        for (int row = -1; row <= 1; row++) {
            for (int column = -1; column <= 1; column++) {
                Frame frame = placed(0, column, row, 0).sample("HHH").render(0L);
                Box box = findColor(frame, WHITE);
                double x = (box.left() + box.right()) / 2.0;
                double y = (box.top() + box.bottom()) / 2.0;
                assertEquals((column == 0) ? 200.0 : ((column == 1) ? 320.0 : 440.0), x, 15.0);
                assertEquals((row == 0) ? 115.0 : ((row == 1) ? 180.0 : 245.0), y, 10.0);
            }
        }
        // The size is the one of the file: two lines are twice as far apart as with half of it
        Frame wrapped = placed(0, 0, 0, 0).sample("Hmmmmm Hmmmmm Hmmmmm Hmmmmm Hmmmmm").render(0L);
        assertTrue(wrapped.countLines() >= 2);
        assertTrue(wrapped.getBox().right() <= 470);
    }

    @Test
    void drawsTheBackground() {
        Frame frame = placed(0, 1, 1, BLUE).sample("x").render(0L);
        assertEquals(new Box(170, 100, 470, 260), findColor(frame, BLUE));
        TextBox small = new TextBox(100, 50, 140, 100);
        assertEquals(new Box(220, 200, 270, 240), findColor(placed(0, 1, 1, BLUE).sample("x", box("tbox", box(small))).render(0L), BLUE));
        assertEquals(new Box(170, 100, 470, 260), findColor(placed(SampleEntry.FILL_REGION, 1, 1, BLUE).sample("x", box("tbox", box(small))).render(0L), BLUE));
        // A sample without text has no background either
        assertTrue(placed(0, 1, 1, BLUE).sample("").render(0L).isEmpty());
    }

    @Test
    void highlightsHaveABoxBehindTheText() {
        Frame colored = normal().sample("HHH HHH", box("hlit", shorts(4, 7)), box("hclr", ints(RED))).render(0L);
        Box red = findColor(colored, RED);
        assertTrue((red.left() > (WIDTH / 2)) && (red.height() > 20));
        assertTrue(count(colored, WHITE) > 50);
        // Without a color, text and background are swapped
        Frame swapped = normal().sample("HHH HHH", box("hlit", shorts(4, 7))).render(0L);
        Box white = swapped.getBox(pixel -> pixel == 0xFFFFFFFF);
        assertEquals(red.right(), white.right(), 1.0);
        assertTrue(count(swapped, WHITE) > (count(colored, WHITE) * 2));
        // The boxes of two characters must not overlap or have a gap
        Frame transparent = normal().sample("HHHHHH", box("hlit", shorts(0, 6)), box("hclr", ints(0xFF000080))).render(0L);
        Box all = transparent.getBox(pixel -> pixel != 0);
        int color = transparent.get(all.left() + 2, all.top() + 2);
        for (int x = all.left() + 2; x < (all.right() - 2); x++) assertEquals(color, transparent.get(x, all.top() + 2));
    }

    @Test
    void karaokeChangesTheColorAtTheRightTime() {
        byte[] karaoke = box("krok", ints(1000), shorts(2), ints(2000), shorts(0, 3), ints(3000), shorts(4, 7));
        byte[] color = box("hclr", ints(RED));
        SubtitleRenderer renderer = normal().sample("HHH HHH", karaoke, color).createRenderer();
        for (int time : new int[] {0, 999, 3000, 5000}) assertEquals(Box.EMPTY, findColor(Frame.of(renderer.render(time * 1000000L, SCREEN), SCREEN), RED), "At " + time);
        assertTrue(findColor(Frame.of(renderer.render(1000000000L, SCREEN), SCREEN), RED).right() <= (WIDTH / 2));
        assertTrue(findColor(Frame.of(renderer.render(2000000000L, SCREEN), SCREEN), RED).left() >= (WIDTH / 2));
        renderer.close();

        // Everything that was sung already stays highlighted
        TimedTextScene continuous = new TimedTextScene(WHOLE_VIDEO).entry(SampleEntry.CONTINUOUS_KARAOKE, 1, -1, 0, SCREEN_BOX, 18, WHITE, "Arial").sample("HHH HHH", karaoke, color);
        Box all = findColor(continuous.render(2500L), RED);
        assertTrue((all.left() < (WIDTH / 2)) && (all.right() > (WIDTH / 2)));

        // The start of the sample is cut off
        TimedTextScene cut = normal().sample(0, 1500, 0L, 5000L, createSample("HHH HHH", karaoke, color));
        assertTrue(findColor(cut.render(400L), RED).right() <= (WIDTH / 2));
        assertTrue(findColor(cut.render(500L), RED).left() >= (WIDTH / 2));
        assertEquals(Box.EMPTY, findColor(cut.render(1500L), RED));
    }

    @Test
    void blinkingTextIsInvisibleFromTimeToTime() {
        SubtitleRenderer renderer = normal().sample("HHH HHH", box("blnk", shorts(4, 7))).createRenderer();
        int visible = 0;
        for (int time = 0; time < 5000; time += 100) {
            Box box = Frame.of(renderer.render(time * 1000000L, SCREEN), SCREEN).getBox();
            assertTrue(box.left() < (WIDTH / 2));
            if (box.right() > ((WIDTH / 2) + 20)) visible++;
        }
        assertEquals(35, visible);
        renderer.close();
    }

    /**
     * Links have no color of their own in the file.
     */
    @Test
    void linksLookDifferent() {
        Frame frame = normal().sample("HHH HHH", box("href", shorts(4, 7), new byte[2])).render(0L);
        assertTrue(findColor(frame, WHITE).right() <= (WIDTH / 2));
        // The line below the text
        assertTrue(frame.getBox().bottom() > normal().sample("HHH HHH").render(0L).getBox().bottom());
    }

    /**
     * The text comes in from the lower edge, waits at its normal place, and leaves at the upper edge.
     */
    @Test
    void scrollsThroughTheBox() {
        int flags = SampleEntry.SCROLL_IN | SampleEntry.SCROLL_OUT;
        SubtitleRenderer renderer = placed(flags, 1, 0, 0).sample("H\nH", box("dlay", ints(2000))).createRenderer();
        List<Integer> tops = new ArrayList<>();
        for (int time : new int[] {1000, 3000, 4000, 5000, 5999, 7000, 9990}) {
            Frame frame = Frame.of(renderer.render(time * 1000000L, SCREEN), SCREEN);
            Box box = frame.getBox();
            // Nothing is visible outside of the box
            assertTrue(frame.isEmpty() || ((box.top() >= 100) && (box.bottom() <= 260)));
            tops.add(box.top());
        }
        assertTrue((tops.get(0) > tops.get(1)) && (tops.get(1) > tops.get(2)), tops.toString());
        assertTrue(tops.get(2).equals(tops.get(3)) && tops.get(2).equals(tops.get(4)), tops.toString());
        assertEquals(placed(0, 1, 0, 0).sample("H\nH").render(0L).getBox().top(), tops.get(2), 1.0);
        assertEquals(0, tops.get(6));
        renderer.close();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void scrollsInEveryDirection(int direction) {
        SubtitleRenderer renderer = placed(SampleEntry.SCROLL_IN | (direction << 7), 1, 1, 0).sample("H").createRenderer();
        Box early = Frame.of(renderer.render(3000000000L, SCREEN), SCREEN).getBox();
        Box late = Frame.of(renderer.render(6000000000L, SCREEN), SCREEN).getBox();
        int x = Integer.signum(late.left() - early.left());
        int y = Integer.signum(late.top() - early.top());
        assertEquals(List.of(List.of(0, -1), List.of(-1, 0), List.of(0, 1), List.of(1, 0)).get(direction), List.of(x, y));
        renderer.close();
    }

    @Test
    void textThatMovesSidewaysIsOnlyWrappedOnDemand() {
        int flags = SampleEntry.SCROLL_IN | (1 << 7);
        String text = "Hmmmmm Hmmmmm Hmmmmm Hmmmmm Hmmmmm";
        assertEquals(1, placed(flags, 0, 0, 0).sample(text).render(9999L).countLines());
        assertTrue(placed(flags, 0, 0, 0).sample(text, box("twrp", new byte[] {1})).render(9999L).countLines() > 1);
    }

    /**
     * The first line is at the right, and lines go from the top to the bottom.
     */
    @Test
    void drawsVerticalText() {
        Frame frame = placed(SampleEntry.VERTICAL_TEXT, -1, 0, 0).sample("HHHH\nHH", styles(style(0, 4, 1, 0, 24, RED))).render(0L);
        Box first = findColor(frame, RED);
        Box second = findColor(frame, WHITE);
        assertTrue((first.height() > first.width()) && (second.right() < first.left()));
        assertTrue((first.right() > 440) && (first.top() < 115));
        assertEquals(first.top(), second.top(), 1.0);
    }

    @Test
    void showsOnlyForcedSubtitlesIfTheUserWantsThat() {
        SubtitleOptions forced = SubtitleOptions.DEFAULT.withOnlyForced(true);
        byte[] marked = createSample("x", box("frcd"));
        assertTrue(normal().options(forced).sample("x").render(0L).isEmpty());
        assertFalse(normal().options(forced).sample(0, 0, 0L, 1000L, marked).render(0L).isEmpty());
        assertFalse(new TimedTextScene(WHOLE_VIDEO).entry(SampleEntry.ALL_FORCED, 1, -1, 0, SCREEN_BOX, 18, WHITE).options(forced).sample("x").render(0L).isEmpty());
    }

    @Test
    void usesTheEntryOfThePacket() {
        TimedTextScene scene = normal().entry(0, 1, -1, 0, SCREEN_BOX, 18, RED).entry(0, 1, 0, 0, SCREEN_BOX, 18, GREEN);
        scene.sample(1, 0, 0L, 100L, createSample("HHH HHH")).sample(2, 0, 100L, 100L, createSample("HHH HHH")).sample(3, 0, 200L, 100L, createSample("HHH HHH")).sample(-1, 0, 200L, 100L, createSample("HHH HHH"));
        assertTrue(findColor(scene.render(0L), RED).top() > (HEIGHT / 2));
        assertTrue(findColor(scene.render(100L), GREEN).bottom() < (HEIGHT / 2));
        assertTrue(scene.render(200L).isEmpty());
    }

    /**
     * Font names must not be able to close a tag.
     */
    @Test
    void strangeFontNamesDoNoHarm() {
        Frame expected = normal().sample("Hello").render(0L);
        for (String font : new String[] {"a}b", "a\\an8", "x(1,2"}) {
            assertArrayEquals(expected.pixels(), new TimedTextScene(WHOLE_VIDEO).entry(0, 1, -1, 0, SCREEN_BOX, 18, WHITE, font).sample("Hello").render(0L).pixels());
        }
    }

    /**
     * Every character has its own style and changes all the time. Without a limit, that would need hundreds of megabytes.
     */
    @Test
    void theNumberOfAnimationsIsLimited() {
        byte[][] records = new byte[1000][];
        byte[][] syllables = new byte[1000][];
        for (int i = 0; i < 1000; i++) {
            records[i] = style(i, i + 1, 1, i % 2, 18, WHITE - (i << 8));
            syllables[i] = join(ints((2 * i) + 1), shorts(0, (i % 2) * 1000));
        }
        byte[] data = createSample("x".repeat(1000), styles(records), box("krok", ints(0), shorts(1000), join(syllables)), box("blnk", shorts(0, 1000)));
        TextSample sample = TextSample.read(data, 0, data.length, false);
        SampleEntry entry = SampleEntry.read(TimedTextSetup.parse(normal().createSetup()).entries().get(0));
        TextPlacement placement = TextPlacement.find(WHOLE_VIDEO, entry, null, WIDTH, HEIGHT);
        TextWriter writer = new TextWriter(sample, entry, placement, ScriptStyles.create(SubtitleStyle.DEFAULT, WIDTH, HEIGHT), HEIGHT, new SampleClock(1000L, 0, 0L), 0, 1000);
        assertTrue(writer.write(false).length() < (1 << 20));
    }

    @Test
    void brokenDataNeverCausesMoreThanWrongPictures() {
        Random random = new Random(9);
        byte[] whole = createSample("Hello world 😀", styles(style(0, 5, 1, 1, 18, RED), style(6, 11, 1, 2, 30, GREEN)), box("hlit", shorts(2, 8)), box("krok", ints(10), shorts(1), ints(50), shorts(0, 5)), box("tbox", box(new TextBox(5, 5, 90, 200))), box("dlay", ints(20)), box("blnk", shorts(3, 9)));
        for (int i = 0; i < 40; i++) {
            TimedTextScene scene = new TimedTextScene((i % 2 == 0) ? MIDDLE : WHOLE_VIDEO).entry(random.nextInt(), random.nextInt(), random.nextInt(4) - 1, random.nextInt(), new TextBox(random.nextInt(), random.nextInt(), random.nextInt(), random.nextInt()), random.nextInt(), random.nextInt(), "x");
            for (int j = 0; j < 5; j++) {
                byte[] data = whole.clone();
                for (int k = 0; k < 5; k++) data[2 + random.nextInt(data.length - 2)] = (byte) random.nextInt();
                scene.sample(0, random.nextInt(), j * 100L, random.nextInt(200), data);
            }
            SubtitleRenderer renderer = scene.createRenderer();
            for (int time = 50; time < 500; time += 100) renderer.render(time * 1000000L, SCREEN);
            renderer.close();
        }
    }

}
