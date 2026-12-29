package de.keksuccino.persephone.media.subtitle.ass.script;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class AssEventsTest {

    private record Expected(int start, int end, int layer, int readOrder) {
    }

    /**
     * Many short events, some that last for the whole time, and groups with the same start.
     */
    private static List<Expected> createEvents(int count, long seed) {
        Random random = new Random(seed);
        List<Expected> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int start = random.nextInt(count / 4) * 40;
            int duration = switch (random.nextInt(50)) {
                case 0 -> count * 10;
                case 1 -> (random.nextInt(500) + 1) * 10;
                default -> 40;
            };
            events.add(new Expected(start, start + duration, random.nextInt(5) - 2, i));
        }
        return events;
    }

    private static void check(List<Expected> expected, AssEvents events, long time) {
        List<Expected> visible = new ArrayList<>();
        long next = Long.MAX_VALUE;
        for (Expected event : expected) {
            if ((event.start <= time) && (time < event.end)) visible.add(event);
            if (event.start > time) next = Math.min(next, event.start);
            if (event.end > time) next = Math.min(next, event.end);
        }
        visible.sort(Comparator.comparingInt(Expected::layer).thenComparingInt(Expected::readOrder));
        List<Expected> found = events.getVisible(time).stream().map(event -> new Expected((int) event.getStart(), (int) (event.getStart() + event.getDuration()), event.getLayer(), event.getReadOrder())).toList();
        assertEquals(visible, found, "at " + time);
        assertEquals(next, events.getNextChange(time), "at " + time);
    }

    private static String formatTime(int time) {
        return "0:0:" + (time / 1000) + "." + String.format("%02d", (time / 10) % 100);
    }

    @Test
    void findsEventsOfFiles() {
        // One level of the tree, two, and three, and the places where they get full
        for (int count : new int[] {4, 16, 17, 256, 257, 5000}) {
            List<Expected> expected = createEvents(count, count);
            StringBuilder text = new StringBuilder("[Events]\nFormat: Layer, Start, End, Text\n");
            for (Expected event : expected) text.append("Dialogue: ").append(event.layer).append(',').append(formatTime(event.start)).append(',').append(formatTime(event.end)).append(",x\n");
            AssEvents events = AssParser.parse(text.toString().getBytes(StandardCharsets.US_ASCII)).getEvents();
            assertEquals(count, events.size());
            Random random = new Random(5L);
            for (int i = 0; i < 100; i++) check(expected, events, random.nextInt(count * 12) - 50);
            for (long time = -1L; time != Long.MAX_VALUE; time = events.getNextChange(time)) {
                if ((count < 5000) || (random.nextInt(50) == 0)) check(expected, events, time);
            }
        }
    }

    @Test
    void addsPacketsInAnyOrder() {
        List<Expected> expected = createEvents(1500, 9L);
        List<Expected> added = new ArrayList<>();
        AssScript script = AssParser.parseHeader(new byte[0]);
        Random random = new Random(1L);
        for (int part = 0; part < 30; part++) {
            // A seek goes to any place, and reads some packets that are there already
            int first = random.nextInt(expected.size() - 100);
            for (Expected event : expected.subList(first, first + 100)) {
                byte[] data = (event.readOrder + "," + event.layer + ",Default,,0,0,0,,x").getBytes(StandardCharsets.US_ASCII);
                script.addPacket(data, 0, data.length, event.start, event.end - event.start);
                if (!added.contains(event)) added.add(event);
            }
            for (int i = 0; i < 20; i++) check(added, script.getEvents(), random.nextInt(16000));
        }
        assertEquals(added.size(), script.getEvents().size());
    }

    @Test
    void keepsWhatDoesNotChange() {
        AssEvents events = AssParser.parse("[Events]\nFormat: Start, End, Text\nDialogue: 0:0:1.0,0:0:5.0,a\nDialogue: 0:0:3.0,0:0:4.0,b\n".getBytes(StandardCharsets.US_ASCII)).getEvents();
        List<AssEvent> first = events.getVisible(1000L);
        assertSame(first, events.getVisible(2999L));
        assertSame(first, events.getVisible(1500L));
        List<AssEvent> second = events.getVisible(3000L);
        assertNotSame(first, second);
        assertEquals(1, first.size());
        assertSame(first.get(0), second.get(0));
        assertSame(first.get(0), events.getVisible(4000L).get(0));
        assertEquals(List.of(), events.getVisible(5000L));
    }

    @Test
    void endsManyOpenEventsQuickly() {
        AssScript script = new AssScript(AssStyle.DEFAULT, 384, 288);
        int count = 200_000;
        assertTimeoutPreemptively(Duration.ofSeconds(5L), () -> {
            // Two start at the same time, and both last until the next two
            for (int i = 0; i < count; i++) script.addText(Integer.toString(i).getBytes(StandardCharsets.US_ASCII), i / 2, 0L);
            for (long time : new long[] {0L, 5L, (count / 2) - 2}) {
                assertEquals(List.of(1L, 1L), script.getEvents().getVisible(time).stream().map(AssEvent::getDuration).toList());
            }
        });
        assertEquals(2, script.getEvents().getVisible(count).size());
    }

}
