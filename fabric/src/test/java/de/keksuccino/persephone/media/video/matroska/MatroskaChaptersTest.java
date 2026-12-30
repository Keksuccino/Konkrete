package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Chapter.Name;
import de.keksuccino.persephone.media.video.container.ChapterType;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class MatroskaChaptersTest {

    private static final int DURATION_SECONDS = 60;
    private static final long SECOND = 1_000_000_000L;
    private static final byte[] NOTHING = new byte[0];

    /**
     * @param languages Elements with the languages of the name.
     */
    private static byte[] display(String name, byte[]... languages) {
        return element(ElementIds.CHAPTER_DISPLAY, element(ElementIds.CHAPTER_STRING, name.getBytes(StandardCharsets.UTF_8)), join(languages));
    }

    /**
     * @param more Other elements of the chapter, also chapters inside of it.
     */
    private static byte[] atom(double startSeconds, String name, byte[]... more) {
        return element(ElementIds.CHAPTER_ATOM, number(ElementIds.CHAPTER_TIME_START, (long) (startSeconds * SECOND)), join(more), display(name));
    }

    private static byte[] end(double seconds) {
        return number(ElementIds.CHAPTER_TIME_END, (long) (seconds * SECOND));
    }

    private static byte[] chapters(byte[]... atoms) {
        return element(ElementIds.CHAPTERS, element(ElementIds.EDITION_ENTRY, atoms));
    }

    private static byte[] videoFile(byte[] chapters) {
        return file(info(DURATION_SECONDS * 1000), tracks(), chapters, cluster(0, simpleBlock(VIDEO, 0, true, data(20, 1))));
    }

    private static List<Chapter> read(byte[] file) throws IOException {
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file));
        List<Chapter> chapters = demuxer.getChapters();
        assertFalse(demuxer.hasMissingChapters());
        // Reading them doesn't disturb anything else
        assertNotNull(demuxer.readPacket());
        assertSame(chapters, demuxer.getChapters());
        return chapters;
    }

    private static List<String> describe(List<Chapter> chapters) {
        return chapters.stream().map(chapter -> ">".repeat(chapter.level()) + chapter.names().get(0).text() + " " + chapter.startSeconds() + "-" + chapter.endSeconds()).toList();
    }

    @Test
    void readsTimesAndNames() throws IOException {
        byte[] names = join(
                display("Größe ♪", text(ElementIds.CHAPTER_LANGUAGE, "ger")),
                // The new element for the language replaces the old ones
                display("Tamanho", text(ElementIds.CHAPTER_LANGUAGE, "eng"), text(ElementIds.CHAPTER_COUNTRY, "us"), text(ElementIds.CHAPTER_LANGUAGE_BCP_47, "pt-BR")),
                display("Tamaño", text(ElementIds.CHAPTER_LANGUAGE, "spa"), text(ElementIds.CHAPTER_COUNTRY, "mx")),
                display("Taxi", text(ElementIds.CHAPTER_LANGUAGE, "fre"), text(ElementIds.CHAPTER_LANGUAGE, "und")),
                display("Size"), display("\n"));
        List<Chapter> chapters = read(videoFile(chapters(
                element(ElementIds.CHAPTER_ATOM, number(ElementIds.CHAPTER_TIME_START, 0), end(10.5), names),
                element(ElementIds.CHAPTER_ATOM, number(ElementIds.CHAPTER_TIME_START, 20 * SECOND + 1), number(ElementIds.CHAPTER_SKIP_TYPE, 2)),
                // Unknown types and chapters without a start
                atom(30, "a", number(ElementIds.CHAPTER_SKIP_TYPE, 99)), element(ElementIds.CHAPTER_ATOM, display("no start")))));
        assertEquals(new Chapter(1, 0, 0, 10 * SECOND + SECOND / 2, ChapterType.CONTENT, List.of(new Name("Größe ♪", "de"), new Name("Tamanho", "pt-BR"), new Name("Tamaño", "es-MX"), new Name("Taxi", "fr"), new Name("Taxi", null), new Name("Size", "en"))), chapters.get(0));
        assertEquals(new Chapter(2, 0, 20 * SECOND + 1, 30 * SECOND, ChapterType.END_CREDITS, List.of()), chapters.get(1));
        assertEquals(new Chapter(3, 0, 30 * SECOND, DURATION_SECONDS * SECOND, ChapterType.CONTENT, List.of(new Name("a", "en"))), chapters.get(2));
        assertEquals(3, chapters.size());
    }

    @Test
    void hiddenAndDisabledChaptersAreLeftOut() throws IOException {
        byte[] hidden = number(ElementIds.CHAPTER_FLAG_HIDDEN, 1);
        List<Chapter> chapters = read(videoFile(chapters(
                atom(0, "a", number(ElementIds.CHAPTER_FLAG_HIDDEN, 0), number(ElementIds.CHAPTER_FLAG_ENABLED, 1), atom(5, "a1"), atom(8, "a2", hidden)),
                atom(10, "b", hidden, atom(12, "b1"), atom(14, "b2", hidden)),
                atom(20, "c", number(ElementIds.CHAPTER_FLAG_ENABLED, 0)))));
        assertEquals(List.of("a 0.0-12.0", ">a1 5.0-12.0", "b1 12.0-60.0"), describe(chapters));
    }

    @Test
    void choosesTheBestEdition() throws IOException {
        byte[] preferred = number(ElementIds.EDITION_FLAG_DEFAULT, 1);
        byte[] ordered = number(ElementIds.EDITION_FLAG_ORDERED, 1);
        byte[] hidden = number(ElementIds.EDITION_FLAG_HIDDEN, 1);
        assertEquals("a", readEditions(new byte[][]{NOTHING, NOTHING}));
        assertEquals("b", readEditions(new byte[][]{NOTHING, preferred, preferred}));
        assertEquals("b", readEditions(new byte[][]{join(hidden, preferred), NOTHING}));
        // The video always gets played from its start to its end, and that's not what an ordered edition is for
        assertEquals("b", readEditions(new byte[][]{join(ordered, preferred), NOTHING}));
        assertEquals("b", readEditions(new byte[][]{ordered, join(ordered, preferred)}));
        assertNull(readEditions(new byte[][]{hidden}));
        // An empty one is never the best one
        assertEquals("a", describe(read(videoFile(element(ElementIds.CHAPTERS, element(ElementIds.EDITION_ENTRY, preferred), element(ElementIds.EDITION_ENTRY, atom(0, "a")))))).get(0).substring(0, 1));
    }

    /**
     * Reads a file with an edition for each of the flags, which come behind the chapters. The chapter of the first one is called "a", the next one "b", and so on.
     */
    private static String readEditions(byte[][] flags) throws IOException {
        byte[][] editions = new byte[flags.length][];
        for (int i = 0; i < flags.length; i++) editions[i] = element(ElementIds.EDITION_ENTRY, atom(i, String.valueOf((char) ('a' + i)), end(i + 1)), flags[i]);
        List<Chapter> chapters = read(videoFile(element(ElementIds.CHAPTERS, editions)));
        return chapters.isEmpty() ? null : chapters.get(0).names().get(0).text();
    }

    @Test
    void orderedChaptersAreInTheOrderOfTheFile() throws IOException {
        byte[] otherFile = element(ElementIds.CHAPTER_SEGMENT_UUID, new byte[16]);
        byte[] atoms = join(atom(30, "a", end(40)), atom(5, "other file", otherFile, end(8), atom(6, "too")), atom(10, "b", end(20)), atom(30, "a", end(40)));
        assertEquals(List.of("b 10.0-20.0", "a 30.0-40.0"), describe(read(videoFile(chapters(number(ElementIds.EDITION_FLAG_ORDERED, 1), atoms)))));
        // Links only count in ordered editions (RFC 9559, section 20.1.3)
        assertEquals(List.of("other file 5.0-8.0", ">too 6.0-8.0", "b 10.0-20.0", "a 30.0-40.0"), describe(read(videoFile(chapters(atoms)))));
    }

    @Test
    void timesAreRelativeToTheStartOfTheVideo() throws IOException {
        byte[] chapters = chapters(atom(0, "a"), atom(95, "b"), atom(110, "c"));
        byte[] file = file(info(0), tracks(), chapters, cluster(100_000, simpleBlock(VIDEO, 0, true, data(20, 1))), cluster(130_000, simpleBlock(VIDEO, 0, true, data(20, 2)), simpleBlock(VIDEO, 100, false, data(20, 3))));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file));
        assertEquals(List.of("b 0.0-10.0", "c 10.0-Infinity"), describe(demuxer.getChapters()));
        demuxer.findDurationNanos();
        assertEquals(demuxer.getDurationNanos(), demuxer.getChapters().get(1).endNanos());
    }

    /**
     * Chapters behind the video can only get found with the SeekHead, and a download gets them last.
     */
    @Test
    void neverWaitsForChaptersAtTheEnd() throws IOException {
        byte[] head = join(info(DURATION_SECONDS * 1000), tracks());
        byte[] video = join(cluster(0, simpleBlock(VIDEO, 0, true, data(20, 1))), cluster(1000, simpleBlock(VIDEO, 0, true, data(5000, 2))));
        byte[] chapters = chapters(atom(0, "a"), atom(10, "b"));
        int seekHeadSize = seekHead(ElementIds.CHAPTERS, 0).length;
        byte[] file = file(seekHead(ElementIds.CHAPTERS, seekHeadSize + head.length + video.length), head, video, chapters);
        for (boolean knownSize : new boolean[]{true, false}) {
            DownloadSource source = new DownloadSource(file);
            source.knownSize = knownSize;
            source.downloaded = 2000;
            MatroskaDemuxer demuxer = new MatroskaDemuxer(source);
            for (int left : new int[]{4000, chapters.length, chapters.length - 5, 1}) {
                source.downloaded = Math.max(source.downloaded, file.length - left);
                assertEquals(List.of(), demuxer.getChapters());
                assertTrue(demuxer.hasMissingChapters());
            }
            source.downloaded = file.length;
            assertEquals(List.of("a 0.0-10.0", "b 10.0-60.0"), describe(demuxer.getChapters()));
            assertFalse(demuxer.hasMissingChapters());
        }
        // The end of the file is missing for good
        assertEquals(List.of(), read(Arrays.copyOf(file, file.length - 10)));
        // The position is wrong
        assertEquals(List.of(), read(file(seekHead(ElementIds.CHAPTERS, 3), head, video)));
    }

    @Test
    void videosWithoutChaptersHaveNothingToWaitFor() throws IOException {
        DownloadSource source = new DownloadSource(videoFile(NOTHING));
        source.downloaded = (int) source.size() - 1;
        MatroskaDemuxer demuxer = new MatroskaDemuxer(source);
        assertEquals(List.of(), demuxer.getChapters());
        assertFalse(demuxer.hasMissingChapters());
    }

    /**
     * Thousands of chapters, and chapters that are thousands of levels deep, must neither need much time nor fail.
     */
    @Test
    void brokenFilesNeverCauseProblems() throws IOException {
        byte[][] atoms = new byte[8000][];
        for (int i = 0; i < atoms.length; i++) atoms[i] = atom((i * 7 % atoms.length) / 1000.0, "a");
        assertTrue(read(videoFile(chapters(atoms))).size() >= 5000);
        ByteArrayOutputStream nested = new ByteArrayOutputStream();
        // Every level has 3 bytes for its time and 9 for the start of the next one
        for (int inner = 100_000; inner >= 0; inner--) nested.writeBytes(join(elementHead(ElementIds.CHAPTER_ATOM, 3 + 12L * inner), number(ElementIds.CHAPTER_TIME_START, 1)));
        assertFalse(read(videoFile(chapters(nested.toByteArray()))).isEmpty());

        byte[] good = chapters(atom(0, "a", end(5), atom(1, "b")), atom(10, "c", number(ElementIds.CHAPTER_SKIP_TYPE, 1)));
        Random random = new Random(3);
        for (int i = 0; i < 2000; i++) {
            byte[] broken = good.clone();
            for (int j = random.nextInt(4); j >= 0; j--) broken[random.nextInt(broken.length)] = (byte) random.nextInt(256);
            List<Chapter> chapters = new ArrayList<>(ChapterReader.read(new EbmlReader(new ArrayByteSource(broken)), 0, 0));
            assertTrue(chapters.size() <= 4);
        }
    }

}
