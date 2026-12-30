package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The less common ways of storing samples.
 */
@Timeout(20)
class Mp4LayoutTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int FRAME_MILLIS = 20;
    /** Makes a track so long that the times of two tracks don't help to find something if one of them is stored behind the other. */
    private static final int SLOW_FRAME_MILLIS = 100;

    @ParameterizedTest
    @ValueSource(ints = {0, 4, 8, 16, 32})
    void readsAllKindsOfSizeLists(int bits) throws IOException {
        Mp4Track track = videoTrack().samplesPerChunk(4).sizeBits(bits);
        for (int i = 0; i < 9; i++) track.add(frame(bits, i), FRAME_MILLIS);
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, track));
        for (int i = 0; i < 9; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * FRAME_MILLIS + " 20 0 key", frame(bits, i));
        assertNull(demuxer.readPacket());
    }

    private static byte[] frame(int bits, int number) {
        return data((bits == 0) ? 50 : (bits == 4) ? 15 - number : (bits == 8) ? 255 - number : 1000 + number, number);
    }

    /**
     * The supported codecs never change the order of the frames. So if frames get shown later than they get decoded, all of them do.
     */
    @ParameterizedTest
    @CsvSource({"HEADER_FIRST, 40", "FRAGMENTS, 40", "HEADER_FIRST, 0", "FRAGMENTS, 0"})
    void usesTheTimesWhenTheFramesGetShown(Layout layout, int offset) throws IOException {
        Mp4Track track = videoTrack().samplesPerChunk(2);
        int[] differences = {0, 5, -5, 9};
        for (int i = 0; i < 4; i++) track.add(data(30, i), FRAME_MILLIS, offset + differences[i], i % 2 == 0);
        Mp4Demuxer demuxer = open(file(layout, track));

        assertEquals(offset * NANOS_PER_MILLI, demuxer.getStartOffsetNanos());
        for (int i = 0; i < 4; i++) assertPacket(demuxer.readPacket(), "VIDEO " + (i * FRAME_MILLIS + differences[i]) + " 20 0 " + ((i % 2 == 0) ? "key" : "-"), data(30, i));
        assertEquals(35 * NANOS_PER_MILLI, demuxer.seek(45 * NANOS_PER_MILLI));
        assertEquals(0, demuxer.seek(35 * NANOS_PER_MILLI - 1));
        assertEquals(35 * NANOS_PER_MILLI, demuxer.seek(Long.MAX_VALUE));
    }

    /**
     * Old files don't tell when their movie fragments start, so they go on where the last sample in front of them got decoded.
     */
    @Test
    void fragmentsWithoutATimeGoOnBehindTheHeader() throws IOException {
        Mp4Track track = videoTrack().samplesPerChunk(2);
        for (int i = 0; i < 12; i++) track.add(data(30, i), FRAME_MILLIS, 40, i % 4 == 0);
        byte[] file = file(Layout.HEADER_AND_FRAGMENTS, track);
        List<String> expected = readAll(open(file));
        for (int i = indexOf(file, "tfdt", 0); i >= 0; i = indexOf(file, "tfdt", i)) System.arraycopy(text("free"), 0, file, i, 4);
        assertEquals(expected, readAll(open(file)));
        assertEquals(160 * NANOS_PER_MILLI, open(file).seek(239 * NANOS_PER_MILLI));
    }

    private static int indexOf(byte[] file, String type, int from) {
        return new String(file, StandardCharsets.ISO_8859_1).indexOf(type, from);
    }

    /**
     * The movie fragment of the video can come after the ones of all other tracks, and a fragment can have a single frame.
     */
    @Test
    void everyTrackCanHaveMovieFragmentsOfItsOwn() throws IOException {
        Mp4Track video = frames(videoTrack().startingAt(499_900), 20);
        Mp4Track[] tracks = {audioTrack(2), audioTrack(3), audioTrack(4), video};
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(tracks)));
        for (int i = 0; i < 20; i++) {
            for (Mp4Track track : tracks) parts.add(fragment(i, false, track));
        }
        Mp4Demuxer demuxer = open(join(parts.toArray(byte[][]::new)));

        assertEquals(499_900 * NANOS_PER_MILLI, demuxer.getStartOffsetNanos());
        assertEquals(FRAME_MILLIS * NANOS_PER_MILLI, demuxer.getVideoTrack().frameDurationNanos());
        assertPacket(demuxer.readPacket(), "AUDIO 100 20 0 key", opusPacket(25, 0));
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", data(100, 0));
    }

    /**
     * Only files with movie fragments have to search for the next audio. The fragments without audio are the only thing that tells about a pause there.
     */
    @Test
    void pausesNeedNothingFromTheRestOfTheFile() throws IOException {
        Mp4Track video = frames(videoTrack().samplesPerChunk(1000 / FRAME_MILLIS), 40 * 1000 / FRAME_MILLIS);
        Mp4Track start = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(50);
        for (int i = 0; i < 200; i++) start.add(opusPacket(25, i), 20);
        Mp4Track end = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(50).startingAt(30_000);
        for (int i = 0; i < 100; i++) end.add(opusPacket(25, i), 20);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.writeBytes(fragmentedStart(video, start));
        int[] ends = new int[40];
        for (int second = 0; second < 40; second++) {
            file.writeBytes((second < 4) ? fragment(second, false, video, start) : fragment(second, false, video));
            if ((second == 30) || (second == 31)) file.writeBytes(fragment(second - 30, false, end));
            ends[second] = file.size();
        }

        assertPausesAreFoundEarly(file.toByteArray(), ends, Mp4Demuxer::new);
    }

    /**
     * In old files, the time of a fragment is the sum of everything in front of it. So audio behind a pause always seems to go on right behind the last one, and must not get replaced by silence only
     * because the pause got found.
     */
    @Test
    void findsPausesInFragmentsWithoutATime() throws IOException {
        Mp4Track video = frames(videoTrack().samplesPerChunk(1000 / FRAME_MILLIS), 40 * 1000 / FRAME_MILLIS);
        Mp4Track audio = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(50);
        for (int i = 0; i < 300; i++) audio.add(opusPacket(25, i), 20);
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        content.writeBytes(fragmentedStart(video, audio));
        int downloaded = 0;
        for (int second = 0; second < 40; second++) {
            if (second == 20) downloaded = content.size();
            content.writeBytes((second < 4) ? fragment(second, false, video, audio) : fragment(second, false, video));
            if ((second == 30) || (second == 31)) content.writeBytes(fragment(second - 26, false, audio));
        }
        byte[] file = content.toByteArray();
        for (int i = indexOf(file, "tfdt", 0); i >= 0; i = indexOf(file, "tfdt", i)) System.arraycopy(text("free"), 0, file, i, 4);
        DownloadSource source = new DownloadSource(file);
        source.downloaded = file.length;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        for (int i = 0; i < 300; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * 20 + " 20 0 key", opusPacket(25, i));
        assertNull(demuxer.readPacket());

        demuxer.seek(0);
        source.downloaded = downloaded;
        for (int i = 0; i < 200; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * 20 + " 20 0 key", opusPacket(25, i));
        // There are 16 seconds without audio, but the next audio could still belong to the last ones
        assertPacket(demuxer.readPacket(), "AUDIO 11000 0 0 key", NOTHING);
        assertThrows(IOException.class, demuxer::readPacket);
    }

    /**
     * Some programs write a sample before they know its duration. They give it no duration and the time of its end.
     */
    @Test
    void repairsTheTimesOfAudioWithoutADuration() throws IOException {
        Mp4Track video = frames(videoTrack(), 8);
        byte[] file = fragmentedStart(video, audioTrack(2));
        for (int i = 0; i < 8; i++) {
            boolean broken = i % 3 == 2;
            // The end can also be rounded
            Mp4Track sample = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).add(opusPacket(25, i), broken ? 0 : 20).startingAt(i * 20 + (broken ? 19 : 0));
            file = join(file, fragment(i, false, video), fragment(0, false, sample));
        }
        assertEquals(readAll(open(file)), Mp4DemuxerTest.readAllWhileDownloading(file, true));
        Mp4Demuxer demuxer = open(file);
        TrackInfo audio = demuxer.getAudioTrack().track();
        for (int time : new int[]{0, 120, 139, 160, 199, 500}) {
            demuxer.selectTracks(audio);
            demuxer.seek(time * NANOS_PER_MILLI);
            Packet packet = demuxer.readPacket();
            int first = (int) (packet.timestampNanos() / NANOS_PER_MILLI / 20);
            assertTrue(first * 20 <= Math.max(0, time - 80));
            for (int i = first; i < 8; i++, packet = demuxer.readPacket()) assertPacket(packet, "AUDIO " + i * 20 + ((i % 3 == 2) ? " 19" : " 20") + " 0 key", opusPacket(25, i));
            assertNull(packet);
        }
    }

    /**
     * Some programs write an empty sample when nothing changes in the picture.
     */
    @ParameterizedTest
    @CsvSource({"HEADER_FIRST", "FRAGMENTS"})
    void leavesOutEmptySamples(Layout layout) throws IOException {
        Mp4Track track = videoTrack().samplesPerChunk(6);
        for (int i = 0; i < 6; i++) track.add((i % 2 == 0) ? data(30, i) : NOTHING, FRAME_MILLIS, 0, i == 0);
        Mp4Demuxer demuxer = open(file(layout, track));
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", data(30, 0));
        assertPacket(demuxer.readPacket(), "VIDEO 40 20 0 -", data(30, 2));
        assertPacket(demuxer.readPacket(), "VIDEO 80 20 0 -", data(30, 4));
        assertNull(demuxer.readPacket());
    }

    /**
     * The header knows far more samples than the file has. Going back from the last one to find a key frame would take too long.
     */
    @Test
    void seeksInLongFilesThatAreCutOff() throws IOException {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("vp08")).samplesPerChunk(100).sizeBits(8);
        for (int i = 0; i < 70_000; i++) track.add(new byte[]{(byte) ((i % 10 == 0) ? 0x10 : 0x11)}, FRAME_MILLIS);
        byte[] file = file(Layout.HEADER_FIRST, track);
        Mp4Demuxer demuxer = open(Arrays.copyOf(file, file.length - 70_000 + 255));
        assertEquals(250 * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.seek(Long.MAX_VALUE));
        assertEquals(5, readAll(demuxer).size());
    }

    /**
     * Behind garbage, a movie fragment can start at any position.
     */
    @Test
    void findsFragmentsAtAllPositions() throws IOException {
        byte[] start = fragmentedStart(videoTrack());
        byte[] fragment = fragment(0, false, frames(videoTrack(), 1));
        for (int i = 0; i < 2000; i += (i < 10) ? 1 : 331) {
            BoxReader reader = new BoxReader(new ArrayByteSource(join(start, data(i + 1, 1), fragment)));
            assertEquals(start.length + i + 1, new FragmentFinder(reader, new Movie(reader)).scan(start.length, Long.MAX_VALUE));
        }
    }

    private static Mp4Track audioTrack(int number) {
        Mp4Track track = new Mp4Track(number, "soun", TIME_SCALE, opusEntry(2, 0)).startingAt(500_000);
        for (int i = 0; i < 20; i++) track.add(opusPacket(25, i), FRAME_MILLIS);
        return track;
    }

    @ParameterizedTest
    @CsvSource({"HEADER_FIRST", "FRAGMENTS"})
    void readsTracksThatAreStoredOneBehindTheOther(Layout layout) throws IOException {
        Mp4Track video = videoTrack().samplesPerChunk((layout == Layout.FRAGMENTS) ? 5 : 1000);
        Mp4Track audio = new Mp4Track(AUDIO, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk((layout == Layout.FRAGMENTS) ? 5 : 1000);
        for (int i = 0; i < 1000; i++) {
            video.add(data(100, i), SLOW_FRAME_MILLIS, 0, i % 10 == 0);
            audio.add(opusPacket(25, i), SLOW_FRAME_MILLIS);
        }
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(video, audio)));
        for (int i = 0; i < video.chunkCount(); i++) parts.add(fragment(i, false, video));
        for (int i = 0; i < audio.chunkCount(); i++) parts.add(fragment(i, false, audio));
        Mp4Demuxer demuxer = open((layout == Layout.FRAGMENTS) ? join(parts.toArray(byte[][]::new)) : file(layout, video, audio));

        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 1000; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * SLOW_FRAME_MILLIS + " 100 0 " + ((i % 10 == 0) ? "key" : "-"), data(100, i));
            for (int i = 0; i < 1000; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * SLOW_FRAME_MILLIS + " 100 0 key", opusPacket(25, i));
            assertNull(demuxer.readPacket());
            assertEquals(0, demuxer.seek(0));
        }
        assertEquals(100_000 * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals(75_000 * NANOS_PER_MILLI, demuxer.seek(75_990 * NANOS_PER_MILLI));
        for (int i = 750; i < 1000; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * SLOW_FRAME_MILLIS + " 100 0 " + ((i % 10 == 0) ? "key" : "-"), data(100, i));
        // The sound has to be right from the key frame on, so it starts earlier
        assertPacket(demuxer.readPacket(), "AUDIO 74900 100 0 key", opusPacket(25, 749));

        // Without the video, that must not look like a long pause
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        for (int i = 0; i < 1000; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * SLOW_FRAME_MILLIS + " 100 0 key", opusPacket(25, i));
        assertNull(demuxer.readPacket());
    }

    /**
     * The fragments of the audio can be much longer than the ones of the video. There is a lot of video without audio between them, but no pause.
     */
    @Test
    void longFragmentsOfAudioHaveNoPausesBetweenThem() throws IOException {
        Mp4Track video = frames(videoTrack().samplesPerChunk(1000 / FRAME_MILLIS), 40 * 1000 / FRAME_MILLIS);
        Mp4Track audio = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(500);
        for (int i = 0; i < 2000; i++) audio.add(opusPacket(25, i), 20);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.writeBytes(fragmentedStart(video, audio));
        for (int second = 0; second < 40; second++) {
            if (second % 10 == 0) file.writeBytes(fragment(second / 10, false, audio));
            file.writeBytes(fragment(second, false, video));
        }
        Mp4Demuxer demuxer = open(file.toByteArray());
        demuxer.selectTracks(demuxer.getAudioTrack().track());

        for (int i = 0; i < 2000; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * 20 + " 20 0 key", opusPacket(25, i));
        assertNull(demuxer.readPacket());
    }

    /**
     * The audio starts after 30 seconds, and only 20 of them are downloaded.
     */
    @Test
    void lateAudioDoesNotWaitForItsStart() throws IOException {
        Mp4Track video = frames(videoTrack().samplesPerChunk(1000 / FRAME_MILLIS), 40 * 1000 / FRAME_MILLIS);
        Mp4Track audio = new Mp4Track(2, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(500).startingAt(30_000);
        for (int i = 0; i < 500; i++) audio.add(opusPacket(25, i), 20);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.writeBytes(fragmentedStart(video, audio));
        int downloaded = 0;
        for (int second = 0; second < 40; second++) {
            if (second == 20) downloaded = file.size();
            file.writeBytes(fragment(second, false, video));
            if (second == 30) file.writeBytes(fragment(0, false, audio));
        }
        DownloadSource source = new DownloadSource(file.toByteArray());
        source.downloaded = downloaded;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        demuxer.selectTracks(demuxer.getAudioTrack().track());

        for (int start : new int[]{0, 8}) {
            source.downloaded = downloaded;
            demuxer.seek(start * 1000L * NANOS_PER_MILLI);
            Packet pause = demuxer.readPacket();
            assertEquals(0, pause.size());
            assertTrue(pause.timestampNanos() >= 15_000L * NANOS_PER_MILLI, "Only up to " + pause.timestampNanos());
            assertThrows(IOException.class, demuxer::readPacket);
            source.downloaded = file.size();
            assertPacket(demuxer.readPacket(), "AUDIO 30000 20 0 key", opusPacket(25, 0));
        }
    }

    @Test
    void findsTheDataOfAllKindsOfFragments() throws IOException {
        byte[] start = join(fragmentedStart(videoTrack()), fullBox("emsg", 0, 0, data(20, 1)));
        // An absolute position, a size and a duration for all samples, own flags for the first one, and two runs behind each other
        byte[] header = fullBox("tfhd", 0, 0x39, ints(VIDEO), longs(start.length + 8), ints(FRAME_MILLIS, 10, 0x10000));
        byte[] runs = join(fullBox("trun", 0, 0x05, ints(2, 20, 0)), fullBox("trun", 0, 0, ints(1)));
        byte[] first = join(box("mdat", data(20, 9), data(10, 1), data(10, 2), data(10, 3)), box("moof", box("traf", header, runs)));
        // Everything is relative to the box, and the samples have different sizes
        byte[] relativeRun = fullBox("trun", 0, 0x201, ints(2, 8 + 12 + 8 + 20 + 28 + 8, 5, 6));
        byte[] second = join(box("moof", box("free", new byte[4]), box("traf", fullBox("tfhd", 0, 0x020008, ints(VIDEO, 30)), relativeRun)), box("mdat", data(5, 4), data(6, 5)));
        Mp4Demuxer demuxer = open(join(start, first, box("styp", text("msdh"), ints(0)), box("abcd", data(30, 1)), second));

        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", data(10, 1));
        assertPacket(demuxer.readPacket(), "VIDEO 20 20 0 -", data(10, 2));
        assertPacket(demuxer.readPacket(), "VIDEO 40 20 0 -", data(10, 3));
        // Without a time, it goes on where the fragment before ended
        assertPacket(demuxer.readPacket(), "VIDEO 60 30 0 key", data(5, 4));
        assertPacket(demuxer.readPacket(), "VIDEO 90 30 0 key", data(6, 5));
        assertNull(demuxer.readPacket());
        assertEquals(120 * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals(60 * NANOS_PER_MILLI, demuxer.seek(89 * NANOS_PER_MILLI));
    }

    /**
     * The decoder of the track can't do anything with samples of another codec, so they must not get read, and nobody should seek to them.
     */
    @Test
    void leavesOutSamplesOfOtherCodecs() throws IOException {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("avc1"), videoEntry("av01"), videoEntry("vp09"), videoEntry("av01")).samplesPerChunk(10).chunkEntries(chunk -> new int[]{2, 1, 3, 4}[chunk]);
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, frames(track, 40)));

        for (int i = 0; i < 40; i++) {
            if (i < 10 || i >= 30) assertPacket(demuxer.readPacket(), "VIDEO " + i * FRAME_MILLIS + " 20 0 " + ((i % 10 == 0) ? "key" : "-"), data(100, i));
        }
        assertNull(demuxer.readPacket());
        assertEquals(0, demuxer.seek(500 * NANOS_PER_MILLI));
        assertEquals(600 * NANOS_PER_MILLI, demuxer.seek(600 * NANOS_PER_MILLI));
    }

    /**
     * An index only helps to find the right place faster.
     */
    @ParameterizedTest
    @CsvSource({"FRAGMENTS_WITH_SEGMENT_INDEX, sidx, 36", "FRAGMENTS_WITH_KEY_FRAME_INDEX, tfra, 24"})
    void survivesAWrongIndex(Layout layout, String type, int firstEntry) throws IOException {
        byte[] file = file(layout, frames(videoTrack().samplesPerChunk(5), 1000));
        int index = indexOf(file, type, 0);
        for (int seed = 0; seed < 20; seed++) {
            byte[] broken = file.clone();
            byte[] garbage = data(1500, seed);
            System.arraycopy(garbage, 0, broken, index - 4 + firstEntry, garbage.length);
            Mp4Demuxer demuxer = open(broken);
            for (int frame : new int[]{999, 501, 12, 777, 0}) {
                int keyFrame = frame / 10 * 10;
                assertEquals(keyFrame * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.seek(frame * FRAME_MILLIS * NANOS_PER_MILLI));
                assertPacket(demuxer.readPacket(), "VIDEO " + keyFrame * FRAME_MILLIS + " 20 0 key", data(100, keyFrame));
            }
        }
    }

    @Test
    void thousandsOfEmptyFragmentsDoNotGetReadAgainAndAgain() throws IOException {
        int count = 20_000;
        Mp4Track video = frames(videoTrack(), 1);
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(video, new Mp4Track(AUDIO, "soun", TIME_SCALE, opusEntry(2, 0))), fragment(0, false, video)));
        for (int i = 0; i < count; i++) parts.add(box("moof", fullBox("mfhd", 0, 0, ints(i))));
        assertReadsOnePacketFast(join(parts.toArray(byte[][]::new)), true, 100L * count);
    }

    /**
     * Without a list of sizes, a few bytes are enough to claim to have billions of samples.
     */
    @ParameterizedTest
    @CsvSource({"vp08, true", "vp08, false", "av01, true", "av01, false"})
    void billionsOfSamplesThatDoNotExistDoNotGetSearched(String codec, boolean knownSize) throws IOException {
        byte[] sizes = fullBox("stsz", 0, 0, ints(100, Integer.MAX_VALUE));
        byte[] durations = fullBox("stts", 0, 0, ints(1, Integer.MAX_VALUE, FRAME_MILLIS));
        byte[] chunks = fullBox("stsc", 0, 0, ints(1, 1, Integer.MAX_VALUE, 1));
        byte[] start = NOTHING;
        // The first round only finds out where the media data starts
        for (int round = 0; round < 2; round++) {
            byte[] table = box("stbl", fullBox("stsd", 0, 0, ints(1), videoEntry(codec)), durations, chunks, sizes, fullBox("stco", 0, 0, ints(1, start.length + 8)));
            byte[] media = box("mdia", fullBox("mdhd", 0, 0, ints(0, 0, TIME_SCALE, 0, 0)), fullBox("hdlr", 0, 0, ints(0), text("vide"), new byte[13]), box("minf", table));
            start = join(fileType(), box("moov", movieHeader(), box("trak", fullBox("tkhd", 0, 1, new byte[80]), media)));
        }
        // An even first byte is a key frame for VP8
        assertReadsOnePacketFast(join(start, box("mdat", data(100, 0)), new byte[90]), knownSize, 20_000);

        byte[] run = fullBox("trun", 0, 0x01, ints(Integer.MAX_VALUE, 8 + 8 + 28 + 20 + 8));
        byte[] fragment = join(box("moof", box("traf", fullBox("tfhd", 0, 0x020018, ints(VIDEO, FRAME_MILLIS, 100)), run)), box("mdat", data(100, 0)));
        assertReadsOnePacketFast(join(fragmentedStart(new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry(codec))), fragment, new byte[90]), knownSize, 20_000);
    }

    /**
     * The first run can't get played, because its sample entry doesn't exist. The search and the reader have to agree on which sample is the key frame.
     */
    @Test
    void findsTheRightSampleBehindOnesThatCannotGetPlayed() throws IOException {
        byte[] broken = box("traf", fullBox("tfhd", 0, 0x02001A, ints(VIDEO, 7, 1, 1)), fullBox("trun", 0, 0, ints(50)));
        byte[] samples = ints(10, 0x02000000, 10, 0x01010000, 10, 0x02000000);
        int size = 8 + broken.length + 8 + 20 + 20 + samples.length;
        byte[] track = box("traf", fullBox("tfhd", 0, 0x020008, ints(VIDEO, FRAME_MILLIS)), fullBox("trun", 0, 0x601, ints(3, size + 8), samples));
        Mp4Demuxer demuxer = open(join(fragmentedStart(videoTrack()), box("moof", broken, track), box("mdat", data(10, 1), data(10, 2), data(10, 3))));

        assertPacket(demuxer.readPacket(), "VIDEO 50 20 0 key", data(10, 1));
        assertPacket(demuxer.readPacket(), "VIDEO 70 20 0 -", data(10, 2));
        assertEquals(90 * NANOS_PER_MILLI, demuxer.seek(100 * NANOS_PER_MILLI));
        assertPacket(demuxer.readPacket(), "VIDEO 90 20 0 key", data(10, 3));
        assertNull(demuxer.readPacket());
    }

    /**
     * Fails if the number of reads isn't in proportion to the size of the file.
     */
    private static void assertReadsOnePacketFast(byte[] file, boolean knownSize, long maxReads) throws IOException {
        ArrayByteSource data = new ArrayByteSource(file);
        Mp4Demuxer demuxer = new Mp4Demuxer(new ByteSource() {

            private long reads;

            @Override
            public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
                if (++this.reads > maxReads) throw new AssertionError("Too many reads");
                return data.read(position, target, offset, length);
            }

            @Override
            public long size() {
                return knownSize ? data.size() : -1;
            }

            @Override
            public void close() {
            }

        });
        demuxer.seek(5000 * NANOS_PER_MILLI);
        assertTrue(readAll(demuxer).size() <= 1);
        demuxer.seek(0);
        assertEquals(1, readAll(demuxer).size());
        demuxer.findDurationNanos();
        assertEquals(0, demuxer.findKeyFrame(Long.MAX_VALUE));
    }

    private static Mp4Track videoTrack() {
        return new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
    }

    /**
     * Adds frames with a key frame every 10 frames.
     */
    private static Mp4Track frames(Mp4Track track, int count) {
        for (int i = 0; i < count; i++) track.add(data(100, i), FRAME_MILLIS, 0, i % 10 == 0);
        return track;
    }

    private static Mp4Demuxer open(byte[] file) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file));
    }

}
