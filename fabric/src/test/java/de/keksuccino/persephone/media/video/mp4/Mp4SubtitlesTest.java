package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.tx3g.TextRegion;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextPacket;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextSetup;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Subtitle tracks. Unlike in all other files, a sample without text says that nothing is visible.
 */
@Timeout(20)
class Mp4SubtitlesTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int ENABLED = 1;
    private static final int DISABLED = 0;
    private static final int SUBTITLES = 3;
    private static final int FRAME_MILLIS = 100;
    private static final byte[] GAP = {0, 0};
    private static final byte[] EMPTY_CUE = box("vtte");

    /**
     * @param flags The display flags.
     */
    private static byte[] entry(int flags) {
        return box("tx3g", new byte[6], shorts(1), ints(flags), new byte[26]);
    }

    private static byte[] webVttEntry(String header) {
        return box("wvtt", new byte[6], shorts(1), box("vttC", text(header)), box("vlab", text("name")));
    }

    private static byte[] sample(String text) {
        return join(shorts(text(text).length), text(text));
    }

    private static byte[] cue(String payload, byte[]... boxes) {
        return box("vttc", join(boxes), box("payl", text(payload)));
    }

    private static Mp4Track track(byte[]... entries) {
        return new Mp4Track(SUBTITLES, "sbtl", TIME_SCALE, entries);
    }

    private static Mp4Track video(int frames) {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01")).shownSize(WIDTH, HEIGHT);
        for (int i = 0; i < frames; i++) track.add(data(40, i), FRAME_MILLIS);
        return track;
    }

    private static Mp4Demuxer open(byte[] file) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file));
    }

    /**
     * Opens a file and selects only its subtitles.
     */
    private static Mp4Demuxer openSubtitles(byte[] file) throws IOException {
        Mp4Demuxer demuxer = open(file);
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(0).track());
        return demuxer;
    }

    private static List<String> read(Mp4Track track) throws IOException {
        return readTexts(openSubtitles(file(Layout.HEADER_FIRST, video(1), track)));
    }

    /**
     * All packets that are left as short texts.
     */
    private static List<String> readTexts(Mp4Demuxer demuxer) throws IOException {
        List<String> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) packets.add(toText(packet));
        return packets;
    }

    /**
     * Start and end in milliseconds, and the content as text.
     */
    private static String toText(Packet packet) {
        assertTrue(packet.keyFrame());
        String content = new String(packet.data(), packet.offset(), packet.size(), StandardCharsets.UTF_8);
        return packet.timestampNanos() / NANOS_PER_MILLI + "-" + (packet.timestampNanos() + packet.durationNanos()) / NANOS_PER_MILLI + " " + content;
    }

    /**
     * What a packet of Timed Text looks like in {@link #toText(Packet)}.
     */
    private static String expected(int start, int end, int entry, int skipped, String text) {
        return start + "-" + end + " " + new String(TimedTextPacket.create(entry, skipped, sample(text)), StandardCharsets.UTF_8);
    }

    @Test
    void findsTheTracksWithEverythingThatTheRendererNeeds() throws IOException {
        byte[] other = box("text", new byte[60]);
        Mp4Track track = new Mp4Track(SUBTITLES, "text", 600, entry(0), other).add(sample("x"), 600).shownSize(50, 10).shownAt(7, 20).info(ENABLED, "ger", "Texts");
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, video(1).shownAt(2, 5), track));
        SubtitleTrackInfo info = demuxer.getSubtitleTracks().get(0);
        assertEquals(new TrackInfo(SUBTITLES, info.track().type(), SubtitleFormat.TX3G.getDisplayName(), "de", "Texts", Set.of(TrackFlag.DEFAULT), null), info.track());
        assertEquals(SubtitleFormat.TX3G, info.format());
        TextRegion region = new TextRegion(5, 15, 1, 1, 50, 10, WIDTH, HEIGHT);
        List<TimedTextSetup.Entry> entries = List.of(new TimedTextSetup.Entry(false, content(entry(0))), new TimedTextSetup.Entry(true, content(other)));
        assertArrayEquals(new TimedTextSetup(region, 600, entries).toBytes(), info.codecPrivate());
        // They only get read if somebody wants them
        assertEquals(1, readAll(demuxer).size());
    }

    private static byte[] content(byte[] box) {
        return Arrays.copyOfRange(box, 8, box.length);
    }

    @Test
    void joinsTheHeadersOfWebVtt() throws IOException {
        String style = "STYLE\n::cue { color: red }";
        Mp4Track track = track(webVttEntry("WEBVTT\n\n" + style), webVttEntry("WEBVTT\n\n" + style), webVttEntry("WEBVTT x\n\nREGION\nid:a"), box("wvtt", new byte[8])).add(cue("x"), 100);
        SubtitleTrackInfo info = open(file(Layout.HEADER_FIRST, video(1), track)).getSubtitleTracks().get(0);
        assertEquals(SubtitleFormat.WEBVTT, info.format());
        assertEquals("WEBVTT\n\n" + style + "\n\n\n\nREGION\nid:a\n\n", new String(info.codecPrivate(), StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @CsvSource({"stpp, SUBTITLE_FORMAT", "c608, SUBTITLE_FORMAT", "mp4s, SUBTITLE_FORMAT", "encs, ENCRYPTED", "enct, ENCRYPTED"})
    void explainsWhyOtherFormatsDoNotWork(String type, Problem problem) throws IOException {
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, video(1), track(box(type, new byte[40])).add(sample("x"), 100)));
        assertTrue(demuxer.getSubtitleTracks().isEmpty());
        assertEquals(problem, demuxer.getTracks().get(1).problem().getProblem());
    }

    /**
     * Many programs only enable the first one of several tracks. That says which one is the default, and not that nobody should use the others.
     */
    @Test
    void onlyOneTrackOfAGroupHasToBeEnabled() throws IOException {
        Mp4Track[] tracks = {video(1), subtitles(3, ENABLED, 3), subtitles(4, DISABLED, 3), subtitles(5, DISABLED, 0), subtitles(6, DISABLED, 7)};
        List<TrackInfo> infos = open(file(Layout.HEADER_FIRST, tracks)).getTracks();
        assertEquals(List.of(Set.of(TrackFlag.DEFAULT), Set.of(), Set.of(TrackFlag.DISABLED), Set.of(TrackFlag.DISABLED)), infos.subList(1, 5).stream().map(TrackInfo::flags).toList());
    }

    private static Mp4Track subtitles(int number, int flags, int group) {
        return new Mp4Track(number, "sbtl", TIME_SCALE, entry(0)).add(sample("x"), 100).info(flags, "und", "").alternateGroup(group);
    }

    @Test
    void findsForcedTracks() throws IOException {
        Mp4Track full = subtitles(3, ENABLED, 0).trackBoxes(box("tref", box("forc", ints(4))));
        Mp4Track allForced = new Mp4Track(5, "sbtl", TIME_SCALE, entry(0xC0000000)).add(sample("x"), 100);
        // Only some of its subtitles are forced
        Mp4Track someForced = new Mp4Track(6, "sbtl", TIME_SCALE, entry(0x40000000)).add(sample("x"), 100);
        List<TrackInfo> infos = open(file(Layout.HEADER_FIRST, video(1), full, subtitles(4, ENABLED, 0), allForced, someForced)).getTracks();
        assertEquals(List.of(false, true, true, false), infos.subList(1, 5).stream().map(info -> info.flags().contains(TrackFlag.FORCED)).toList());
    }

    /**
     * 20 seconds with one text per second that is visible for 600 ms. The numbers of the texts are their start in seconds.
     */
    private static Mp4Track texts() {
        Mp4Track track = track(entry(0)).samplesPerChunk(4);
        for (int i = 0; i < 20; i++) track.add(sample("Text " + i), 600).add(GAP, 400);
        return track;
    }

    @ParameterizedTest
    @EnumSource
    void readsAndFindsSubtitlesInAllLayouts(Layout layout) throws IOException {
        // Both tracks have 10 chunks
        Mp4Demuxer demuxer = openSubtitles(file(layout, video(200).samplesPerChunk(20), texts()));
        List<String> all = readTexts(demuxer);
        assertEquals(20, all.size());
        for (int i = 0; i < 20; i++) assertEquals(expected(i * 1000, i * 1000 + 600, 0, 0, "Text " + i), all.get(i));
        for (int time = 0; time < 21000; time += 199) {
            demuxer.seek(time * NANOS_PER_MILLI);
            List<String> left = readTexts(demuxer);
            assertEquals(all.subList(20 - left.size(), 20), left);
            // Everything that is still visible or comes later
            assertTrue(left.size() >= Math.min(20, 20 - (time + 400) / 1000), time + ": " + left.size());
            assertTrue(left.size() <= 21 - time / 1000, time + ": " + left.size());
        }
    }

    /**
     * The numbers of the entries start with 1 in the file and with 0 in the packets.
     */
    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "HEADER_AND_FRAGMENTS"})
    void tellsTheSampleEntryOfEveryPacket(Layout layout) throws IOException {
        Mp4Track track = track(entry(0), entry(1), entry(2)).chunkEntries(chunk -> 3 - chunk);
        for (int i = 0; i < 4; i++) track.add(sample("x"), 100);
        List<String> packets = readTexts(openSubtitles(file(layout, video(4), track)));
        // Movie fragments use the first entry here
        int[] entries = (layout == Layout.HEADER_FIRST) ? new int[] {2, 1, 0} : new int[] {2, 1, 0, 0};
        for (int i = 0; i < entries.length; i++) assertEquals(expected(i * 100, (i + 1) * 100, entries[i], 0, "x"), packets.get(i));
    }

    @Test
    void appliesTheEditList() throws IOException {
        Mp4Track track = track(entry(0)).add(sample("a"), 1000).add(GAP, 500).add(sample("b"), 1000).add(sample("c"), 1000);
        // Nothing for 200 ms, then 400 to 1700, and then 2300 to 2800
        track.trackBoxes(edits(200, -1, 1300, 400, 500, 2300));
        assertEquals(List.of(expected(200, 800, 0, 400, "a"), expected(1300, 1500, 0, 0, "b"), expected(1500, 1700, 0, 800, "b"), expected(1700, 2000, 0, 0, "c")), read(track));
    }

    @Test
    void textsWithoutADurationOnlyCountAtTheEnd() throws IOException {
        assertEquals(List.of(expected(100, 200, 0, 0, "b"), expected(200, 200, 0, 0, "c")), read(track(entry(0)).add(GAP, 100).add(sample("a"), 0).add(sample("b"), 100).add(sample("c"), 0)));
    }

    /**
     * The end of a text has to be exactly the start of the next one, or there is a flicker between them.
     */
    @Test
    void roundingLeavesNoGaps() throws IOException {
        Mp4Track track = new Mp4Track(SUBTITLES, "sbtl", 30000, entry(0));
        for (int i = 0; i < 500; i++) track.add(sample("x"), 1001);
        Mp4Demuxer demuxer = openSubtitles(file(Layout.HEADER_FIRST, video(1), track));
        long end = 0;
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            assertEquals(end, packet.timestampNanos());
            end = packet.timestampNanos() + packet.durationNanos();
        }
        assertEquals(500 * 1001 * 1_000_000_000L / 30000, end, 1);
    }

    @Test
    void everyCueOfAWebVttSampleIsAPacket() throws IOException {
        Mp4Track track = track(webVttEntry("WEBVTT"));
        track.add(cue("One\nline", box("iden", text("first\nid")), box("sttg", text("line:0 align:start"))), 1000);
        track.add(join(cue("One\nline"), box("vtta", text("a note")), cue("Two", box("ctim", text("01:02:03.004")))), 3_600_000);
        track.add(EMPTY_CUE, 500).add(join(cue("Three", box("ctim", text("5 seconds"))), cue("")), 1);
        assertEquals(List.of("0-1000 first id\n00:00:00.000 --> 00:00:01.000 line:0 align:start\nOne\nline", "1000-3601000 \n00:00:01.000 --> 01:00:01.000 \nOne\nline", "1000-3601000 \n01:02:03.004 --> 02:02:03.004 \nTwo", "3601500-3601501 \n01:00:01.500 --> 01:00:01.501 \nThree"), read(track));
    }

    /**
     * The times inside of a cue are the ones of the original file, so the clock of a packet has to go on if the edit list cuts off its start.
     */
    @Test
    void theClockOfACueKnowsWhatGotCutOff() throws IOException {
        Mp4Track track = track(webVttEntry("WEBVTT")).add(EMPTY_CUE, 500).add(join(cue("a"), cue("b", box("ctim", text("10:00.000")))), 1000).trackBoxes(edits(500, 700));
        assertEquals(List.of("0-500 \n00:00:00.700 --> 00:00:01.200 \na", "0-500 \n00:10:00.200 --> 00:10:00.700 \nb"), read(track));
    }

    /**
     * A subtitle can be visible for minutes, and files don't always have a sample for the time without subtitles.
     */
    @ParameterizedTest
    @ValueSource(ints = {5, 110, 300})
    void findsTextsInDistantFragments(int fragments) throws IOException {
        Mp4Track video = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
        for (int i = 0; i < fragments; i++) video.add(data(2000, i), 1000);
        // The fifth fragment has a text that is visible until the end
        Mp4Track text = track(entry(0)).add(sample("long"), (fragments - 4) * 1000).startingAt(4000);
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(video, text)));
        for (int i = 0; i < fragments; i++) {
            if (i == 4) parts.add(fragment(0, false, text));
            parts.add(fragment(i, false, video));
        }
        Mp4Demuxer demuxer = openSubtitles(join(parts.toArray(byte[][]::new)));
        String expected = expected(4000, fragments * 1000, 0, 0, "long");
        assertEquals(List.of(expected), readTexts(demuxer));
        demuxer.seek((Math.min(fragments, 110) - 1) * 1000 * NANOS_PER_MILLI);
        assertEquals(List.of(expected), readTexts(demuxer));
    }

    /**
     * Some programs write all subtitles into the first fragment.
     */
    @Test
    void findsTextsThatAreAllAtTheStart() throws IOException {
        Mp4Track video = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
        Mp4Track texts = track(entry(0)).samplesPerChunk(1000);
        for (int i = 0; i < 300; i++) {
            video.add(data(2000, i), 1000);
            texts.add(sample("Text " + i), 600).add(GAP, 400);
        }
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(video, texts), fragment(0, false, texts)));
        for (int i = 0; i < 300; i++) parts.add(fragment(i, false, video));
        Mp4Demuxer demuxer = openSubtitles(join(parts.toArray(byte[][]::new)));
        demuxer.seek(250_100 * NANOS_PER_MILLI);
        assertEquals(expected(250_000, 250_600, 0, 0, "Text 250"), toText(demuxer.readPacket()));
        assertEquals(49, readTexts(demuxer).size());
    }

    /**
     * Web videos get downloaded while they play. Somebody who jumps to a place that is there already must not wait for the rest of the video, only because no subtitle is close.
     */
    @ParameterizedTest
    @CsvSource({"true", "false"})
    void aSearchDoesNotWaitForDownloads(boolean knownSize) throws IOException {
        Mp4Track video = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
        for (int i = 0; i < 20; i++) video.add(data(500, i), 1000);
        Mp4Track text = track(entry(0)).add(sample("late"), 1000).startingAt(15000);
        byte[] file = fragmentedStart(video, text);
        int downloaded = 0;
        for (int i = 0; i < 20; i++) {
            if (i == 10) downloaded = file.length;
            file = join(file, fragment(i, false, video), (i == 15) ? fragment(0, false, text) : NOTHING);
        }
        DownloadSource source = new DownloadSource(file);
        source.downloaded = downloaded;
        source.knownSize = knownSize;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        demuxer.selectTracks(demuxer.getSubtitleTracks().get(0).track());
        for (int time : new int[] {5000, 9999, 1000}) {
            source.downloaded = downloaded;
            assertEquals(time * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI));
            // There is no subtitle in the first half, so reading has to wait
            assertThrows(IOException.class, demuxer::readPacket);
            source.downloaded = file.length;
            assertEquals(expected(15000, 16000, 0, 0, "late"), toText(demuxer.readPacket()));
            assertNull(demuxer.readPacket());
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "FRAGMENTS", "OLD_FRAGMENTS", "HEADER_AND_FRAGMENTS"})
    void continuesAfterEveryFailedRead(Layout layout) throws IOException {
        Mp4Track track = track(webVttEntry("WEBVTT"));
        for (int i = 0; i < 8; i++) track.add((i % 3 == 2) ? EMPTY_CUE : join(cue("a" + i), cue("b" + i)), 100);
        byte[] file = file(layout, video(8), track);
        List<String> expected = readTexts(openSubtitles(file));
        DownloadSource source = new DownloadSource(file);
        Mp4Demuxer demuxer = null;
        List<String> packets = new ArrayList<>();
        while (true) {
            try {
                if (demuxer == null) {
                    Mp4Demuxer opened = new Mp4Demuxer(source);
                    opened.selectTracks(opened.getSubtitleTracks().get(0).track());
                    demuxer = opened;
                }
                Packet packet = demuxer.readPacket();
                if (packet == null) break;
                packets.add(toText(packet));
            } catch (IOException ex) {
                assertTrue(source.downloaded < file.length);
                source.downloaded += 5;
            }
        }
        assertEquals(12, packets.size());
        assertEquals(expected, packets);
    }

    @Test
    void brokenFilesNeverCauseMoreThanAnException() throws IOException {
        Random random = new Random(5);
        Mp4Track vtt = track(webVttEntry("WEBVTT")).add(join(cue("a", box("iden", text("x"))), cue("b", box("ctim", text("00:01.000")))), 100).add(EMPTY_CUE, 100);
        for (Mp4Track track : List.of(vtt, track(entry(0), box("text", new byte[70])).add(sample("abc"), 100).add(GAP, 50).trackBoxes(edits(500, 20)))) {
            for (Layout layout : List.of(Layout.HEADER_FIRST, Layout.FRAGMENTS)) {
                byte[] file = file(layout, video(2), track);
                for (int i = 0; i < 150; i++) {
                    byte[] broken = file.clone();
                    for (int j = random.nextInt(4); j >= 0; j--) broken[random.nextInt(broken.length)] = (byte) (random.nextBoolean() ? random.nextInt() : random.nextInt(4) - 1);
                    try {
                        Mp4Demuxer demuxer = open(broken);
                        for (SubtitleTrackInfo info : demuxer.getSubtitleTracks()) {
                            demuxer.selectTracks(info.track());
                            for (int packets = 0; packets < 1000 && demuxer.readPacket() != null; packets++);
                            demuxer.seek(random.nextInt(300) * NANOS_PER_MILLI);
                            demuxer.readPacket();
                        }
                    } catch (IOException ignored) {
                        // That's fine for a broken file
                    }
                }
            }
        }
    }

}
