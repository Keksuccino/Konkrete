package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttPacket;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.BLUE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LIME;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.LINE;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.RED;
import static de.keksuccino.persephone.media.subtitle.vtt.VttScene.SCREEN;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttRendererTest {

    private static final long MILLI = 1_000_000L;
    private static final String KARAOKE = "::cue(:past) { color: transparent; background: red } ::cue(:future) { color: transparent; background: lime }";

    @Test
    void framesStayTheSameObjects() {
        VttRenderer renderer = new VttScene().cue(1000, 3000, "", "Hello").cue(2000, 4000, "line:0", "World").createRenderer();
        assertEquals(List.of(), renderer.render(0L, SCREEN));
        assertEquals(1000L * MILLI, renderer.getUnchangedUntil(0L), MILLI);
        List<SubtitleImage> first = renderer.render(1000L * MILLI, SCREEN);
        assertEquals(1, first.size());
        assertEquals(2000L * MILLI, renderer.getUnchangedUntil(1000L * MILLI), MILLI);
        assertSame(first, renderer.render(1900L * MILLI, new SubtitleCanvas(1280, 720, 1280, 720)));
        // The new one doesn't change the image of the old one
        List<SubtitleImage> second = renderer.render(2000L * MILLI, SCREEN);
        assertEquals(2, second.size());
        assertTrue(second.stream().anyMatch(image -> image == first.get(0)));
        assertEquals(1, renderer.render(3500L * MILLI, SCREEN).size());
        assertEquals(List.of(), renderer.render(4000L * MILLI, SCREEN));
        assertEquals(Long.MAX_VALUE, renderer.getUnchangedUntil(4000L * MILLI));
        renderer.close();
    }

    @Test
    void worksWithEverySize() {
        VttRenderer renderer = new VttScene().css("::cue { background: lime; color: transparent }").cue("", "xxxxxxxx").createRenderer();
        for (int[] size : new int[][] {{1920, 1080}, {720, 1280}, {40, 20}}) {
            SubtitleCanvas screen = new SubtitleCanvas(size[0], size[1], 1280, 720);
            Box box = Frame.of(renderer.render(0L, screen), screen).getBox(LIME);
            assertEquals(size[1], box.bottom());
            // The size of the text depends on the smaller side
            assertEquals(Math.min(size[0], size[1]) * 0.05 * 1.362, box.height(), 1.0);
        }
        for (int size = 0; size < 3; size++) assertEquals(List.of(), renderer.render(0L, new SubtitleCanvas(size, size, 1280, 720)));
        renderer.close();
    }

    @Test
    void timestampsChangeTheColors() {
        VttRenderer renderer = new VttScene().css(KARAOKE).cue("", "<b>one</b><00:01.000><b>two</b><00:02.000><b>three</b>").createRenderer();
        Frame start = VttScene.render(renderer, 500L);
        assertEquals(Box.EMPTY, start.getBox(RED));
        assertEquals(1000L * MILLI, renderer.getUnchangedUntil(500L * MILLI), MILLI);
        Box future = start.getBox(LIME);
        // The first word gets red as soon as the time of the second one is over
        Frame middle = VttScene.render(renderer, 1500L);
        assertEquals(future.left(), middle.getBox(RED).right());
        assertTrue(middle.getBox(LIME).left() > future.left());
        assertEquals(future.right(), middle.getBox(LIME).right());
        Frame end = VttScene.render(renderer, 3000L);
        assertEquals(Box.EMPTY, end.getBox(LIME));
        assertEquals(middle.getBox(LIME).left(), end.getBox(RED).right());
        // Going back works too
        assertArrayEquals(start.pixels(), VttScene.render(renderer, 500L).pixels());
        renderer.close();
    }

    private static void add(VttRenderer renderer, long time, long duration, String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        byte[] packet = VttPacket.create("", time, duration, "", data, 0, data.length);
        renderer.add(packet, 0, packet.length, time * MILLI, duration * MILLI);
    }

    @Test
    void theNextPartOfACueKeepsItsPlace() {
        VttRenderer renderer = new VttRenderer(VttFile.createTrack(("WEBVTT\n\nSTYLE\n" + KARAOKE).getBytes(StandardCharsets.UTF_8), null), new SubtitleFonts(false), null);
        String text = "<c.bg_red><00:02.500><b>x</b></c>";
        // The other cue is only there at first, so the second part would have more space
        add(renderer, 0L, 2000L, "<c.bg_blue>first</c>");
        add(renderer, 1000L, 1000L, text);
        add(renderer, 2000L, 1000L, text);
        Box before = VttScene.render(renderer, 1500L).getBox(LIME);
        assertEquals(720 - LINE, before.bottom());
        assertEquals(before, VttScene.render(renderer, 2100L).getBox(LIME));
        assertEquals(Box.EMPTY, VttScene.render(renderer, 2600L).getBox(LIME));
        assertEquals(720 - LINE, VttScene.render(renderer, 2600L).getBox().bottom());
        renderer.close();
        VttRenderer later = new VttRenderer(VttFile.createTrack(new byte[0], null), new SubtitleFonts(false), null);
        add(later, 2000L, 1000L, "<c.bg_red>x</c>");
        assertEquals(720, VttScene.render(later, 2100L).getBox(RED).bottom());
        later.close();
    }

    @Test
    void theUserCanChangeTheLook() {
        SubtitleStyle style = new SubtitleStyle("Noto Sans", 52.0F, 0xFF00FF00, 0xFF0000FF, 4.0F, 0xFFFF0000, 0.0F, 40, false);
        Frame frame = new VttScene().style(style).cue("", "HHH").render(0L);
        // The text is a bit larger than in a browser, and the height of a line is the size
        Box text = frame.getBox(LIME);
        assertEquals(52.0 * 0.714 / 1.519, text.height(), 2.0);
        assertTrue(text.bottom() < (720 - 40));
        Box all = frame.getBox();
        assertEquals(text.left() - 4, all.left(), 1);
        assertEquals(text.bottom() + 4, all.bottom(), 1);
        assertEquals(BLUE, frame.get(text.left() - 2, (text.top() + text.bottom()) / 2));
        // The style sheet of the file still counts more
        assertEquals(LIME, new VttScene().style(style).css("::cue { background: lime }").cue("line:0 align:left position:0%", "x").render(0L).get(41, 41));
    }

    @Test
    void bringsAllCuesOfABrokenFile() {
        // 3000 at the same time, with a place for each of them
        VttScene scene = new VttScene();
        Random random = new Random(1L);
        for (int i = 0; i < 3000; i++) scene.cue(0, 1000 + i, "line:" + random.nextInt(101) + "% position:" + random.nextInt(101) + "% size:10%", "<v x>" + i);
        assertTrue(scene.render(0L).getBox().height() > 700);
    }

    @Test
    void brokenFilesNeverThrow() {
        String text = "WEBVTT\n\nSTYLE\n::cue(b, :future) { font: italic 2em/1.2 serif; text-shadow: 1px 2px 3px red; outline: 1px dashed; opacity: 0.5 }\n\nREGION\nid:a\nwidth:40%\nscroll:up\n\nid\n00:00.000 --> 00:09.000 region:a\n<v Bob>Hi <b>there</b> &amp; <00:01.000>you\n\n"
                + "00:00.500 --> 00:09.000 vertical:rl line:10%,end position:20% size:50%\n<ruby>\u6F22<rt>\u304B</rt></ruby><u>gy</u> \u05D0 <lang ja>x</lang>\n\n00:01.000 --> 00:09.000 line:-2 align:start\n<c.red.bg_blue>x\ny</c>";
        SubtitleCanvas screen = new SubtitleCanvas(160, 90, 160, 90);
        SubtitleFonts fonts = new SubtitleFonts(false);
        Random random = new Random(1);
        for (int i = 0; i < 300; i++) {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            for (int j = random.nextInt(12); j > 0; j--) data[10 + random.nextInt(data.length - 10)] = data[random.nextInt(data.length)];
            VttRenderer renderer = new VttRenderer(VttFile.parse(data, null), fonts, null);
            for (long time = 0L; time < 2000L; time += 400L) {
                // Checks that nothing is outside of the screen
                Frame.of(renderer.render(time * MILLI, screen), screen);
                assertTrue(renderer.getUnchangedUntil(time * MILLI) >= (time * MILLI));
            }
            renderer.close();
        }
    }

    @Test
    void changesNothingWithoutAReason() {
        VttRenderer renderer = new VttScene().cue("", "Hello <i>World</i>").createRenderer();
        int[] first = VttScene.render(renderer, 0L).pixels();
        SubtitleCanvas other = new SubtitleCanvas(640, 360, 1280, 720);
        assertNotSame(renderer.render(0L, SCREEN), renderer.render(0L, other));
        assertArrayEquals(first, VttScene.render(renderer, 0L).pixels());
        assertNotEquals(0, first[(700 * 1280) + 640]);
        renderer.close();
    }

}
