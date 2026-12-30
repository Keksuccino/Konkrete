package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttFileTest {

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static List<String> getIds(VttFile file, long time) {
        return file.getActive(time).stream().map(VttCue::getId).toList();
    }

    private static void add(VttFile file, String id, long clock, String text, long time, long duration) {
        byte[] content = bytes(text);
        byte[] packet = VttPacket.create(id, clock, duration, "", content, 0, content.length);
        // The packet can be anywhere in its array
        byte[] data = new byte[packet.length + 7];
        System.arraycopy(packet, 0, data, 3, packet.length);
        file.addPacket(data, 3, packet.length, time, duration);
    }

    @Test
    void sortsVisibleCues() {
        VttFile file = VttFile.parse(bytes("WEBVTT\n\nlate\n00:02.000 --> 00:05.000\nx\n\nshort\n00:01.000 --> 00:04.000\nx\n\nlong\n00:01.000 --> 00:06.000\nx\n\nlong2\n00:01.000 --> 00:06.000\nx"), null);
        assertEquals(List.of("long", "long2", "short"), getIds(file, 1000L));
        assertEquals(List.of("long", "long2", "short", "late"), getIds(file, 2000L));
        assertEquals(List.of("long", "long2", "late"), getIds(file, 4000L));
        assertEquals(List.of(), getIds(file, 6000L));
        assertEquals(1000L, file.getNextChange(0L));
        assertEquals(2000L, file.getNextChange(1000L));
        assertEquals(Long.MAX_VALUE, file.getNextChange(6000L));
    }

    @Test
    void keepsTheObjectsOfVisibleCues() {
        VttFile file = VttFile.parse(bytes("WEBVTT\n\n00:01.000 --> 00:06.000\nx\n\n00:02.000 --> 00:03.000\nx"), null);
        List<VttCue> first = file.getActive(1000L);
        assertSame(first, file.getActive(1999L));
        List<VttCue> second = file.getActive(2000L);
        assertNotSame(first, second);
        assertSame(first.get(0), second.get(0));
        assertSame(first.get(0), file.getActive(5000L).get(0));
    }

    @Test
    void readsPackets() {
        VttFile file = VttFile.createTrack(bytes("WEBVTT\n\nSTYLE\n::cue{}\n\nREGION\nid:a"), "de");
        assertEquals(1, file.getStyleSheets().size());
        add(file, "one", 0L, "<b>x</b>", 1000L, 2000L);
        add(file, "", 500L, "y", 5000L, 1000L);
        // The same one again, like after a seek
        add(file, "one", 0L, "<b>x</b>", 1000L, 2000L);
        assertEquals(2, file.size());
        VttCue cue = file.getActive(1000L).get(0);
        assertEquals("one", cue.getId());
        assertEquals("de", cue.getRoot().getLanguage());
        assertEquals(3000L, cue.getEndTime());
        assertEquals(500L, cue.toTextTime(1500L));
        assertEquals(1500L, file.getActive(5999L).get(0).toTextTime(6000L));
        assertEquals(List.of(), getIds(file, 6000L));
    }

    @Test
    void packetsWithoutADurationEndAtTheNextOne() {
        VttFile file = VttFile.createTrack(new byte[0], null);
        add(file, "a", 0L, "x", 1000L, 0L);
        assertEquals(List.of("a"), getIds(file, 50_000L));
        add(file, "b", 0L, "x", 3000L, 0L);
        assertEquals(List.of("a"), getIds(file, 2999L));
        assertEquals(List.of("b"), getIds(file, 3000L));
    }

    @Test
    void leavesOutBrokenPackets() {
        VttFile file = VttFile.createTrack(new byte[0], null);
        for (String packet : new String[] {"", "\n", "x", "\nx\ny", "a\nb\n00:01.000 --> 00:02.000\nx"}) file.addPacket(bytes(packet), 0, bytes(packet).length, 0L, 1000L);
        assertEquals(0, file.size());
    }

    @Test
    void recognizesTheNextPartOfACue() {
        VttFile file = VttFile.createTrack(new byte[0], null);
        add(file, "a", 1000L, "x", 1000L, 1000L);
        add(file, "a", 2000L, "x", 2000L, 1000L);
        add(file, "a", 2500L, "x", 3000L, 1000L);
        add(file, "a", 4000L, "y", 4000L, 1000L);
        VttCue first = file.getActive(1000L).get(0);
        VttCue second = file.getActive(2000L).get(0);
        VttCue otherClock = file.getActive(3000L).get(0);
        VttCue otherText = file.getActive(4000L).get(0);
        assertTrue(first.isContinuedBy(second));
        assertFalse(second.isContinuedBy(first));
        assertFalse(first.isContinuedBy(otherClock));
        assertFalse(second.isContinuedBy(otherClock));
        assertFalse(otherClock.isContinuedBy(otherText));
    }

    @Test
    void cuesOfFilesAreAlwaysComplete() {
        VttFile file = VttFile.parse(bytes("WEBVTT\n\n00:01.000 --> 00:02.000\nx\n\n00:02.000 --> 00:03.000\nx"), null);
        assertFalse(file.getActive(1000L).get(0).isContinuedBy(file.getActive(2000L).get(0)));
    }

}
