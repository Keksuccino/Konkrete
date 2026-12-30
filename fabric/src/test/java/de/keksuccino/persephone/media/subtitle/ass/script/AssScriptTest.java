package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.ass.script.AssMarquee.Direction;
import de.keksuccino.persephone.media.subtitle.srt.ScriptStyles;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Scripts that other formats build out of their subtitles.
 */
class AssScriptTest {

    private static AssScript create() {
        return new AssScript(List.of(ScriptStyles.create(SubtitleStyle.DEFAULT, 1280, 720)), 1280, 720);
    }

    @Test
    void keepsEverythingThatGetsAdded() {
        AssMarquee marquee = new AssMarquee(Direction.RIGHT, -1, 20, 300, 4000, -500, 700, 9000, 10000);
        AssScript script = create();
        script.addEvent(-2, "Default", 10, 20, 30, marquee, "one, two", 1000L, 500L);
        script.addEvent(1, "Default", 0, 0, 0, null, "three", 1000L, 0L);
        List<AssEvent> events = script.getEvents().getVisible(1200L);
        assertEquals(List.of(-2, 1), events.stream().map(AssEvent::getLayer).toList());
        assertEquals(marquee, events.get(0).getMarquee());
        assertNull(events.get(1).getMarquee());
        assertEquals(List.of(1000L, 500L), List.of(events.get(0).getStart(), events.get(0).getDuration()));
    }

    /**
     * After a seek, the same packets come again.
     */
    @Test
    void sameEventsAreOnlyThereOnce() {
        AssScript script = create();
        for (int i = 0; i < 2; i++) {
            script.addEvent(0, "Default", 0, 0, 0, null, "a", 1000L, 500L);
            script.addEvent(0, "Default", 0, 0, 0, null, "b", 1000L, 500L);
        }
        assertEquals(2, script.getEvents().size());
    }

    /**
     * It's only for formats that get turned into scripts, and no other program knows it.
     */
    @Test
    void filesCannotUseAMarquee() {
        String text = "[Events]\nFormat: Layer, Start, End, Style, Marquee, , Effect, Text\nDialogue: 0,0:00:00.00,0:00:09.00,Default,0;1;2;3;4;5;6;7;8,0;1;2;3;4;5;6;7;8,0;1;2;3;4;5;6;7;8,x\n";
        List<AssEvent> events = AssParser.parse(text.getBytes(StandardCharsets.UTF_8)).getEvents().getVisible(1000L);
        assertEquals(1, events.size());
        assertNull(events.get(0).getMarquee());
    }

}
