package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Chapter.Name;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class Mp4ChaptersTest {

    private static final int DURATION_SECONDS = 60;
    private static final int TEXT = 3;

    /**
     * A video with one picture per second.
     *
     * @param chapterTracks Numbers of the tracks with its chapters.
     */
    private static Mp4Track video(int... chapterTracks) {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
        for (int i = 0; i < DURATION_SECONDS; i++) track.add(data(20, i), 1000);
        return (chapterTracks.length > 0) ? track.trackBoxes(box("tref", box("chap", ints(chapterTracks)))) : track;
    }

    private static Mp4Track textTrack(int number, String type, int timeScale) {
        return new Mp4Track(number, "text", timeScale, box(type, new byte[60]));
    }

    private static byte[] name(byte[] text, byte[]... boxes) {
        return join(shorts(text.length), text, join(boxes));
    }

    private static byte[] name(String text) {
        return name(text(text));
    }

    /**
     * The list in the header.
     *
     * @param count What the list says about the number of its chapters.
     * @param end More bytes behind the last chapter.
     * @param chapters The start in seconds and the name of every chapter.
     */
    private static byte[] rawList(int version, int count, byte[] end, Object... chapters) {
        byte[][] entries = new byte[chapters.length / 2][];
        for (int i = 0; i < entries.length; i++) {
            byte[] name = (chapters[i * 2 + 1] instanceof byte[] bytes) ? bytes : text((String) chapters[i * 2 + 1]);
            entries[i] = join(longs(Math.round(((Number) chapters[i * 2]).doubleValue() * 1.0E7)), new byte[]{(byte) name.length}, name);
        }
        return box("udta", box("free", new byte[4]), fullBox("chpl", version, 0, new byte[(version == 0) ? 0 : 4], new byte[]{(byte) count}, join(entries), end));
    }

    private static byte[] list(Object... chapters) {
        return rawList(1, chapters.length / 2, NOTHING, chapters);
    }

    private static List<Chapter> read(byte[] file) throws IOException {
        Mp4Demuxer demuxer = new Mp4Demuxer(new ArrayByteSource(file));
        List<Chapter> chapters = demuxer.getChapters();
        assertFalse(demuxer.hasMissingChapters());
        assertSame(chapters, demuxer.getChapters());
        // Reading them doesn't disturb anything else
        assertNotNull(demuxer.readPacket());
        assertEquals(1, demuxer.getTracks().size());
        return chapters;
    }

    private static List<String> describe(List<Chapter> chapters) {
        return chapters.stream().map(chapter -> chapter.names().stream().map(Name::text).toList() + " " + chapter.startSeconds() + "-" + chapter.endSeconds()).toList();
    }

    @ParameterizedTest
    @EnumSource(value = Layout.class, names = {"HEADER_FIRST", "HEADER_LAST", "LARGE", "UNKNOWN_SIZE"})
    void readsTracksInSeveralLanguages(Layout layout) throws IOException {
        Mp4Track german = textTrack(TEXT, "text", 600).info(0, "ger", "").add(name("Größe"), 6000).add(name("Zwei"), 6000).add(name("Drei"), 24000);
        // Has another time scale and only two of the three chapters
        Mp4Track english = textTrack(TEXT + 1, "tx3g", 1000).info(0, "eng", "").add(name("Size"), 10_000).add(name("Two"), 30_000);
        List<Chapter> chapters = read(file(layout, video(TEXT, TEXT + 1), german, english));
        assertEquals(List.of(new Name("Größe", "de"), new Name("Size", "en")), chapters.get(0).names());
        assertEquals(List.of(new Name("Zwei", "de"), new Name("Two", "en")), chapters.get(1).names());
        assertEquals(List.of(new Name("Drei", "de")), chapters.get(2).names());
        assertEquals(List.of("[Größe, Size] 0.0-10.0", "[Zwei, Two] 10.0-20.0", "[Drei] 20.0-60.0"), describe(chapters));
    }

    /**
     * The same chapter can have slightly different times in two tracks, but the closest one is always the right one.
     */
    @Test
    void shortChaptersKeepTheirNamesInAllLanguages() throws IOException {
        Mp4Track german = textTrack(TEXT, "text", 1000).info(0, "ger", "").add(name("Eins"), 40).add(name("Zwei"), 30).add(name("Drei"), 9930);
        Mp4Track english = textTrack(TEXT + 1, "text", 1000).info(0, "eng", "").add(name("One"), 45).add(name("Two"), 26).add(name("Three"), 9929);
        List<Chapter> chapters = read(file(Layout.HEADER_FIRST, video(TEXT, TEXT + 1), german, english));
        assertEquals(List.of("[Eins, One] 0.0-0.04", "[Zwei, Two] 0.04-0.07", "[Drei, Three] 0.07-10.0"), describe(chapters));
    }

    @Test
    void readsAllKindsOfTexts() throws IOException {
        byte[] encoding = box("encd", ints(0x100));
        Mp4Track track = textTrack(TEXT, "text", TIME_SCALE)
                .add(name(bytes("\uFEFFGröße ♪", StandardCharsets.UTF_16BE)), 1000)
                .add(name(bytes("\uFEFFGröße ♪", StandardCharsets.UTF_16LE)), 1000)
                .add(name(text("Größe ♪"), encoding), 1000)
                .add(name(NOTHING, encoding), 1000)
                .add(name(text("a\r\nb".repeat(3000))), 1000);
        List<Chapter> chapters = read(file(Layout.HEADER_FIRST, video(TEXT), track));
        for (int i = 0; i < 3; i++) assertEquals("Größe ♪", chapters.get(i).names().get(0).text());
        assertEquals(List.of(), chapters.get(3).names());
        assertTrue(chapters.get(4).names().get(0).text().startsWith("a ba b"));
        assertEquals(5, chapters.size());
    }

    private static byte[] bytes(String text, Charset charset) {
        return text.getBytes(charset);
    }

    /**
     * The samples of a track can't have gaps between them, so a sample without a text stands for one.
     */
    @Test
    void samplesWithoutTextAreGaps() throws IOException {
        Mp4Track track = textTrack(TEXT, "tx3g", TIME_SCALE).add(name(""), 2000).add(name("a"), 8000).add(name("b"), 5000).add(name(""), 5000).add(name("c"), 10_000).add(NOTHING, 30_000);
        assertEquals(List.of("[a] 2.0-10.0", "[b] 10.0-15.0", "[c] 20.0-30.0"), describe(read(file(Layout.HEADER_FIRST, video(TEXT), track))));
        // Except if there is nothing else
        assertEquals(List.of("[] 0.0-2.0", "[] 2.0-60.0"), describe(read(file(Layout.HEADER_FIRST, video(TEXT), textTrack(TEXT, "tx3g", TIME_SCALE).add(name(""), 2000).add(name(""), 58_000)))));
    }

    @Test
    void editListsMoveAndCutChapters() throws IOException {
        Mp4Track track = textTrack(TEXT, "text", 100).trackBoxes(edits(5000, -1, 10_000, 1500, 10_000, 3500));
        track.add(name("before"), 1000).add(name("a"), 1000).add(name("b"), 700).add(name("cut out"), 500).add(name("c"), 800).add(name("behind"), 5000);
        assertEquals(List.of("[a] 5.0-10.0", "[b] 10.0-15.0", "[c] 15.0-20.0", "[behind] 20.0-25.0"), describe(read(file(Layout.HEADER_FIRST, video(TEXT), track))));
    }

    @Test
    void readsTheListInTheHeader() throws IOException {
        byte[] list = rawList(1, 3, NOTHING, 0, "a", 10.5, "", 20, "Größe");
        assertEquals(List.of("[a] 0.0-10.5", "[] 10.5-20.0", "[Größe] 20.0-60.0"), describe(read(file(Layout.HEADER_FIRST, list, video()))));
        assertEquals(List.of("[a] 5.0-60.0"), describe(read(file(Layout.HEADER_FIRST, rawList(0, 1, NOTHING, 5, "a"), video()))));
        // A single byte has no space for the real number of chapters
        Object[] many = new Object[600];
        for (int i = 0; i < 300; i++) {
            many[i * 2] = i / 10.0;
            many[i * 2 + 1] = "name " + i;
        }
        assertEquals("name 299", read(file(Layout.HEADER_FIRST, rawList(1, 300, NOTHING, many), video())).get(299).names().get(0).text());
        // Unused space behind the last one, and an entry that is cut off
        assertEquals(1, read(file(Layout.HEADER_FIRST, rawList(1, 1, new byte[50], 5, "a"), video())).size());
        assertEquals(1, read(file(Layout.HEADER_FIRST, rawList(1, 9, new byte[5], 5, "a"), video())).size());
        // Names with more than 255 bytes can end in the middle of a character
        assertEquals("ä".repeat(127), read(file(Layout.HEADER_FIRST, rawList(1, 1, NOTHING, 5, Arrays.copyOf(text("ä".repeat(200)), 255)), video())).get(0).names().get(0).text());
    }

    @Test
    void choosesTheBetterOneOfTwoLists() throws IOException {
        // Both say the same, so the track is better. It knows the language and where the last chapter ends
        Mp4Track track = textTrack(TEXT, "text", TIME_SCALE).info(0, "ger", "").add(name("a"), 10_000).add(name("b"), 10_000);
        List<Chapter> chapters = read(file(Layout.HEADER_FIRST, list(0, "x", 10.02, "y"), video(TEXT), track));
        assertEquals(List.of("[a] 0.0-10.0", "[b] 10.0-20.0"), describe(chapters));
        assertEquals("de", chapters.get(0).names().get(0).language());
        // Some programs always let the first chapter of the track start at 0, and leave out the ones without a name
        assertEquals(List.of("[x] 5.0-15.0", "[y] 15.0-60.0"), describe(read(file(Layout.HEADER_FIRST, list(5, "x", 15, "y"), video(TEXT), track))));
        assertEquals(List.of("[x] 0.0-10.0", "[] 10.0-20.0", "[z] 20.0-60.0"), describe(read(file(Layout.HEADER_FIRST, list(0, "x", 10, "", 20, "z"), video(TEXT), track))));
        // The list only has one chapter
        assertEquals(List.of("[a] 0.0-10.0", "[b] 10.0-20.0"), describe(read(file(Layout.HEADER_FIRST, list(0, "x"), video(TEXT), track))));
        // Movie fragments have no chapters
        assertEquals(List.of("[x] 0.0-Infinity"), describe(read(file(Layout.FRAGMENTS, list(0, "x"), video(TEXT), track))));
    }

    @Test
    void ignoresTracksWithPicturesAndUnknownFormats() throws IOException {
        Mp4Track pictures = new Mp4Track(TEXT, "vide", TIME_SCALE, videoEntry("jpeg")).add(data(20, 1), 60_000);
        Mp4Track unknown = textTrack(TEXT + 1, "stpp", TIME_SCALE).add(name("x"), 60_000);
        Mp4Track text = textTrack(TEXT + 2, "text", TIME_SCALE).add(name("a"), 60_000);
        // The last number belongs to no track
        assertEquals(List.of("[a] 0.0-60.0"), describe(read(file(Layout.HEADER_FIRST, video(TEXT, TEXT + 1, TEXT + 2, 77), pictures, unknown, text))));
        assertEquals(List.of(), read(file(Layout.HEADER_FIRST, video(TEXT), pictures)));
        assertEquals(List.of(), read(file(Layout.HEADER_FIRST, video())));
    }

    /**
     * The times are in the header, but the names are somewhere between the pictures.
     */
    @Test
    void neverWaitsForNames() throws IOException {
        Mp4Track track = textTrack(TEXT, "text", TIME_SCALE).add(name("a"), 10_000).add(name("b"), 50_000);
        byte[] file = file(Layout.HEADER_FIRST, video(TEXT), track);
        DownloadSource source = new DownloadSource(file);
        int second = new String(file, StandardCharsets.ISO_8859_1).lastIndexOf("\0\1b") + 3;
        source.downloaded = second - 1;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        assertEquals(List.of("[a] 0.0-10.0", "[] 10.0-60.0"), describe(demuxer.getChapters()));
        assertTrue(demuxer.hasMissingChapters());
        assertSame(demuxer.getChapters(), demuxer.getChapters());
        source.downloaded = second;
        assertEquals(List.of("[a] 0.0-10.0", "[b] 10.0-60.0"), describe(demuxer.getChapters()));
        assertFalse(demuxer.hasMissingChapters());
        // The end of the file is missing for good
        assertEquals(List.of("[a] 0.0-10.0", "[] 10.0-60.0"), describe(read(Arrays.copyOf(file, second - 1))));

        // The list in the header has the names already
        source = new DownloadSource(file(Layout.HEADER_FIRST, list(0, "x", 10, "y"), video(TEXT), track));
        source.downloaded = (int) source.size() - 60 * 20;
        demuxer = new Mp4Demuxer(source);
        assertEquals(List.of("[x] 0.0-10.0", "[y] 10.0-60.0"), describe(demuxer.getChapters()));
        source.downloaded = (int) source.size();
        assertEquals(List.of("[a] 0.0-10.0", "[b] 10.0-60.0"), describe(demuxer.getChapters()));
    }

    @Test
    void brokenFilesNeverCauseProblems() throws IOException {
        Mp4Track track = textTrack(TEXT, "text", TIME_SCALE).trackBoxes(edits(60_000, 0)).add(name("a"), 10_000).add(name("b"), 10_000).add(name("c"), 0);
        assertEquals(List.of("[a] 0.0-10.0", "[b] 10.0-20.0", "[c] 20.0-60.0"), describe(read(file(Layout.HEADER_LAST, video(TEXT), track))));
        // Many tracks that claim to have a huge number of chapters
        Mp4Track[] tracks = new Mp4Track[201];
        tracks[0] = video(IntStream.range(TEXT, TEXT + 200).toArray());
        for (int i = 0; i < 200; i++) {
            tracks[i + 1] = textTrack(TEXT + i, "text", TIME_SCALE).sizeBits(0);
            for (int j = 0; j < 100; j++) tracks[i + 1].add(name("name"), 100);
        }
        List<Chapter> chapters = read(file(Layout.HEADER_FIRST, tracks));
        assertEquals(100, chapters.size());
        assertEquals(50, chapters.get(0).names().size());

        byte[] good = file(Layout.HEADER_LAST, list(0, "a", 10, "b", 20, "c"), video(TEXT), track);
        int header = new String(good, StandardCharsets.ISO_8859_1).lastIndexOf("tkhd");
        Random random = new Random(5);
        for (int i = 0; i < 3000; i++) {
            byte[] broken = good.clone();
            for (int j = random.nextInt(3); j >= 0; j--) broken[header + random.nextInt(broken.length - header)] = (byte) random.nextInt(256);
            assertTrue(new Mp4Demuxer(new ArrayByteSource(broken)).getChapters().size() <= 5000);
        }
    }

}
