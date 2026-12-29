package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class Mp4DemuxerTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int FRAMES = 600;
    private static final int FRAME_MILLIS = 20;
    private static final int FRAMES_PER_CHUNK = 10;
    /** Doesn't fit to the size of the chunks, so there are movie fragments with a key frame in the middle and movie fragments without one. */
    private static final int KEY_FRAME_DISTANCE = 25;
    private static final int PRE_ROLL_MILLIS = 80;

    @ParameterizedTest
    @EnumSource
    void readsTheSamplesOfAllTracksInTheOrderOfTheFile(Layout layout) throws IOException {
        Mp4Demuxer demuxer = open(video(layout));

        for (int chunk = 0; chunk < FRAMES; chunk += FRAMES_PER_CHUNK) {
            for (int i = chunk; i < chunk + FRAMES_PER_CHUNK; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * FRAME_MILLIS + " 20 0 " + ((i % KEY_FRAME_DISTANCE == 0) ? "key" : "-"), frame(i));
            for (int i = chunk; i < chunk + FRAMES_PER_CHUNK; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * FRAME_MILLIS + " 20 0 key", opusPacket(30 + i % 3, i));
        }
        assertNull(demuxer.readPacket());
        assertNull(demuxer.readPacket());
        assertEquals(layout.isFragmented() ? -1 : FRAMES * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.getDurationNanos());
        assertEquals(FRAMES * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals(0, demuxer.getStartOffsetNanos());
    }

    @ParameterizedTest
    @EnumSource
    void seeksToTheLastKeyFrameBeforeTheTime(Layout layout) throws IOException {
        Mp4Demuxer demuxer = open(video(layout));
        Random random = new Random(1);
        for (int i = 0; i < 100; i++) {
            long time = switch (i) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> 0;
                default -> random.nextInt(FRAMES * FRAME_MILLIS) * NANOS_PER_MILLI - ((i % 3 == 0) ? 1 : 0);
            };
            assertSeek(demuxer, time);
        }
    }

    @Test
    void startsLongEnoughBeforeTheTimeWithoutTheVideo() throws IOException {
        Mp4Demuxer demuxer = open(video(Layout.FRAGMENTS));
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        for (int millis : new int[]{0, 50, 5000, 11_990}) {
            assertEquals(millis * NANOS_PER_MILLI, demuxer.seek(millis * NANOS_PER_MILLI));
            int first = Math.max(0, millis - PRE_ROLL_MILLIS) / FRAME_MILLIS;
            for (int i = first; i < Math.min(first + 5, FRAMES); i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * FRAME_MILLIS + " 20 0 key", opusPacket(30 + i % 3, i));
        }
    }

    @Test
    void searchesKeyFramesWithoutChangingThePosition() throws IOException {
        Mp4Demuxer demuxer = open(video(Layout.HEADER_FIRST));
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", frame(0));
        assertEquals(5000 * NANOS_PER_MILLI, demuxer.findKeyFrame(5490 * NANOS_PER_MILLI));
        assertPacket(demuxer.readPacket(), "VIDEO 20 20 0 -", frame(1));
    }

    /**
     * A hidden key frame has a time right behind the picture before it, but that picture stays visible until the next frame that isn't hidden.
     */
    @Test
    void hiddenKeyFramesOnlyCountOnceTheirPictureIsVisible() throws IOException {
        byte key = 0x10;
        byte hiddenKey = 0x00;
        byte delta = 0x11;
        List<byte[]> packets = List.of(new byte[]{key}, new byte[]{delta}, new byte[]{hiddenKey}, new byte[]{delta}, new byte[]{delta}, new byte[]{hiddenKey});
        int[] times = {0, 40, 41, 80, 120, 121};
        // The list of key frames is wrong, but VP8 tells it in every packet
        Mp4Demuxer demuxer = open(videoFile(VideoCodec.VP8, packets, i -> times[i], 39, i -> i % 2 == 1));

        for (int time : new int[]{79, 80, 125, 0, 41, 170}) {
            boolean visible = time >= 80;
            assertEquals((visible ? 80 : 0) * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI), "seek to " + time);
            assertPacket(demuxer.readPacket(), visible ? "VIDEO 41 39 0 key" : "VIDEO 0 40 0 key", packets.get(visible ? 2 : 0));
        }
        assertEquals(160 * NANOS_PER_MILLI, demuxer.getDurationNanos());
    }

    /**
     * Without a list of key frames, every sample is one, but some programs just forget to write it.
     */
    @ParameterizedTest
    @CsvSource({"vp09, 82, 86, HEADER_FIRST", "vp09, 82, 86, FRAGMENTS", "av01, 32021000, 32023000, HEADER_FIRST", "av01, 32021000, 32023000, FRAGMENTS"})
    void doesNotGoToFramesThatOnlyClaimToBeKeyFrames(String codec, String key, String delta, Layout layout) throws IOException {
        byte[] keyFrame = HexFormat.of().parseHex(key);
        byte[] otherFrame = HexFormat.of().parseHex(delta);
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry(codec)).samplesPerChunk(4);
        for (int i = 0; i < 30; i++) track.add((i % 10 == 0) ? keyFrame : otherFrame, FRAME_MILLIS);
        assertFindsRealKeyFrames(open(file(layout, track)), keyFrame, otherFrame);
    }

    @Test
    void anEmptyListOfKeyFramesIsLikeNone() throws IOException {
        byte[] keyFrame = {(byte) 0x82};
        byte[] otherFrame = {(byte) 0x86};
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("vp09"));
        for (int i = 0; i < 30; i++) track.add((i % 10 == 0) ? keyFrame : otherFrame, FRAME_MILLIS, 0, i == 0);
        byte[] file = file(Layout.HEADER_FIRST, track);
        // The number of entries is behind the type and the version
        ByteBuffer.wrap(file).putInt(new String(file, StandardCharsets.ISO_8859_1).indexOf("stss") + 8, 0);
        assertFindsRealKeyFrames(open(file), keyFrame, otherFrame);
    }

    private static void assertFindsRealKeyFrames(Mp4Demuxer demuxer, byte[] keyFrame, byte[] otherFrame) throws IOException {
        for (int time : new int[]{399, 599, 200, 0}) {
            int start = time / 200 * 200;
            assertEquals(start * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI));
            assertPacket(demuxer.readPacket(), "VIDEO " + start + " 20 0 key", keyFrame);
            assertPacket(demuxer.readPacket(), "VIDEO " + (start + 20) + " 20 0 -", otherFrame);
        }
    }

    /**
     * Files without an edit list start where their first track does, like recordings of live streams.
     */
    @ParameterizedTest
    @CsvSource({"500000, 500000, 500000", "500000, 500030, 500000", "500000, 499970, 499970", "0, 30, 0"})
    void movesFilesThatStartLater(int videoStart, int audioStart, int start) throws IOException {
        Mp4Demuxer demuxer = open(file(Layout.FRAGMENTS, small(4).startingAt(videoStart), smallAudio(4).startingAt(audioStart)));
        assertEquals(start * NANOS_PER_MILLI, demuxer.getStartOffsetNanos());
        List<Packet> packets = packets(demuxer);
        assertPacket(packets.get(0), "VIDEO " + (videoStart - start) + " 20 0 key", data(40, 0));
        assertPacket(packets.get(2), "AUDIO " + (audioStart - start) + " 20 0 key", opusPacket(25, 100));
        assertEquals((Math.max(videoStart, audioStart) - start + 80) * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals((videoStart - start + 60) * NANOS_PER_MILLI, demuxer.seek(Long.MAX_VALUE));
    }

    @ParameterizedTest
    @EnumSource
    void playsAndSeeksInUnfinishedDownloads(Layout layout) throws IOException {
        if (layout == Layout.HEADER_LAST || layout == Layout.LARGE) return;
        byte[] file = video(layout);
        DownloadSource source = new DownloadSource(file);
        source.downloaded = file.length / 2;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        for (int frame : new int[]{200, 30, 130, 0, 260}) assertSeek(demuxer, frame * FRAME_MILLIS * NANOS_PER_MILLI);
        if (layout.isFragmented()) assertEquals(-1, demuxer.findDurationNanos());

        demuxer.seek(0);
        assertPacket(demuxer.readPacket(), "VIDEO 0 20 0 key", frame(0));
        // The second half isn't there yet, so the read gets aborted. Nothing can get lost by that.
        assertThrows(IOException.class, () -> {
            demuxer.seek(500 * FRAME_MILLIS * NANOS_PER_MILLI);
            demuxer.readPacket();
        });
        source.downloaded = file.length;
        assertSeek(demuxer, 500 * FRAME_MILLIS * NANOS_PER_MILLI);
        assertEquals(FRAMES * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    @ParameterizedTest
    @CsvSource({"HEADER_FIRST, true", "HEADER_FIRST, false", "HEADER_LAST, true", "FRAGMENTS, true", "FRAGMENTS, false", "OLD_FRAGMENTS, false", "HEADER_AND_FRAGMENTS, false"})
    void continuesWithTheSamePacketAfterAnAbortedRead(Layout layout, boolean knownSize) throws IOException {
        byte[] file = file(layout, small(8), smallAudio(8));
        assertEquals(readAll(open(file)), readAllWhileDownloading(file, knownSize));
    }

    /**
     * Most reads fail at first, and then get repeated once a few more bytes are there.
     */
    static List<String> readAllWhileDownloading(byte[] file, boolean knownSize) throws IOException {
        DownloadSource source = new DownloadSource(file);
        source.knownSize = knownSize;
        Mp4Demuxer demuxer = null;
        List<String> packets = new ArrayList<>();
        while (true) {
            try {
                if (demuxer == null) demuxer = new Mp4Demuxer(source);
                Packet packet = demuxer.readPacket();
                if (packet == null) break;
                packets.add(describe(packet));
            } catch (VideoFormatException ex) {
                throw ex;
            } catch (IOException ex) {
                source.downloaded += 7;
            }
        }
        return packets;
    }

    /**
     * Every packet has to come as soon as its last byte is there. Only the header can be necessary before.
     */
    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "UNKNOWN_SIZE", "FRAGMENTS", "FRAGMENTS_WITH_SEGMENT_INDEX", "OLD_FRAGMENTS"})
    void waitsForNothingButThePacketItself(Layout layout) throws IOException {
        byte[] file = file(layout, small(8), smallAudio(8));
        DownloadSource source = new DownloadSource(file);
        source.downloaded = new String(file, StandardCharsets.ISO_8859_1).indexOf("mdat") + 4;
        Mp4Demuxer demuxer = new Mp4Demuxer(source);
        int position = 0;
        for (Packet expected : packets(open(file))) {
            position = indexOf(file, expected.data(), position) + expected.size();
            // The last audio packet also has to know if there is another one
            source.downloaded = Math.min(file.length, position + (expected.timestampNanos() >= 7 * 20 * NANOS_PER_MILLI ? 200 : 0));
            assertEquals(describe(expected), describe(demuxer.readPacket()));
        }
    }

    @ParameterizedTest
    @CsvSource({"HEADER_FIRST, true", "HEADER_FIRST, false", "HEADER_LAST, true", "FRAGMENTS, true", "FRAGMENTS, false", "FRAGMENTS_WITH_KEY_FRAME_INDEX, true", "HEADER_AND_FRAGMENTS, true"})
    void filesThatAreCutOffJustEndEarlier(Layout layout, boolean knownSize) throws IOException {
        byte[] file = file(layout, small(8), smallAudio(8));
        List<String> expected = readAll(open(file));
        int playable = 0;
        for (int size = 0; size < file.length; size++) {
            DownloadSource source = new DownloadSource(Arrays.copyOf(file, size));
            source.downloaded = size;
            source.knownSize = knownSize;
            try {
                Mp4Demuxer demuxer = new Mp4Demuxer(source);
                List<String> packets = readAll(demuxer);
                assertEquals(expected.subList(0, packets.size()), packets);
                long time = demuxer.seek(100 * NANOS_PER_MILLI);
                assertEquals(time, demuxer.findKeyFrame(100 * NANOS_PER_MILLI));
                Packet keyFrame = packets(demuxer).stream().filter(Packet::isVideo).findFirst().orElse(null);
                if (knownSize && !packets.isEmpty()) assertEquals(time, keyFrame.timestampNanos());
                demuxer.findDurationNanos();
                playable = packets.size();
            } catch (VideoFormatException ex) {
                assertEquals(0, playable);
            }
        }
        // Only the header at the end can be missing completely
        assertTrue(playable >= expected.size() - 1 || layout == Layout.HEADER_LAST);
    }

    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "FRAGMENTS", "OLD_FRAGMENTS", "FRAGMENTS_WITH_KEY_FRAME_INDEX"})
    void brokenFilesNeverCauseOtherProblems(Layout layout) throws IOException {
        byte[] file = file(layout, small(8).trackBoxes(edits(100, 20, 40, 130)), smallAudio(8));
        Random random = new Random(3);
        for (int i = 0; i < 2500; i++) {
            byte[] broken = file.clone();
            for (int change = random.nextInt(4); change >= 0; change--) {
                broken[random.nextInt(broken.length)] = (byte) (random.nextBoolean() ? random.nextInt(256) : 0xFF >> random.nextInt(9));
            }
            DownloadSource source = new DownloadSource(broken);
            source.downloaded = broken.length;
            source.knownSize = i % 2 == 0;
            Mp4Demuxer demuxer;
            try {
                demuxer = new Mp4Demuxer(source);
            } catch (VideoFormatException ex) {
                continue;
            }
            assertTrue(readAll(demuxer).size() < 5000);
            demuxer.findDurationNanos();
            demuxer.seek(random.nextInt(200) * NANOS_PER_MILLI);
            demuxer.readPacket();
        }
    }

    @Test
    void goesOnBehindBrokenFragments() throws IOException {
        byte[] file = video(Layout.FRAGMENTS);
        List<String> expected = readAll(open(file));
        byte[] garbage = new byte[file.length / 60];
        new Random(5).nextBytes(garbage);
        System.arraycopy(garbage, 0, file, garbage.length * 20, garbage.length);

        List<String> packets = readAll(open(file));
        assertTrue(packets.size() >= expected.size() - 6 * FRAMES_PER_CHUNK);
        // Behind the garbage, everything is right again
        assertEquals(expected.subList(expected.size() - 700, expected.size()), packets.subList(packets.size() - 700, packets.size()));
    }

    @Test
    void tellsWhyAFileCannotGetPlayed() {
        assertProblem(Problem.NO_VIDEO_TRACK, file(Layout.HEADER_FIRST, smallAudio(2)));
        assertProblem(Problem.BROKEN_DATA, join(fileType(), box("mdat", data(50, 1))));
        assertProblem(Problem.BROKEN_DATA, join(fileType(), Arrays.copyOf(small(2).trackBox(2, 0, false), 60)));
        // Images have the same structure
        assertProblem(Problem.CONTAINER, join(fileType(), fullBox("meta", 0, 0), box("mdat", data(50, 1))));
        for (byte[] file : List.of(new byte[0], new byte[7], data(500, 1), text("just some text"))) assertProblem(Problem.CONTAINER, file);
    }

    @ParameterizedTest
    @CsvSource({"24, ftyp, true", "1, mdat, true", "0, mdat, true", "700000000, mdat, true", "8, wide, true", "5000, moov, true", "24, abcd, false", "5, ftyp, false", "1700000000, free, false"})
    void recognizesFilesByTheirFirstBox(int size, String type, boolean supported) {
        assertEquals(supported, Mp4Demuxer.isSupported(join(ints(size), text(type))));
    }

    private static void assertProblem(Problem problem, byte[] file) {
        assertEquals(problem, assertThrows(VideoFormatException.class, () -> open(file)).getProblem());
    }

    /**
     * Seeks and checks the next packets of both tracks.
     */
    private static void assertSeek(Mp4Demuxer demuxer, long time) throws IOException {
        int frame = (int) Math.max(0, Math.min(FRAMES - 1, Math.floorDiv(time, FRAME_MILLIS * NANOS_PER_MILLI))) / KEY_FRAME_DISTANCE * KEY_FRAME_DISTANCE;
        assertEquals(frame * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.seek(time));
        Packet video = null;
        Packet audio = null;
        while (video == null || audio == null) {
            Packet packet = demuxer.readPacket();
            if (packet.isVideo() && video == null) video = packet;
            if (!packet.isVideo() && audio == null) audio = packet;
        }
        assertPacket(video, "VIDEO " + frame * FRAME_MILLIS + " 20 0 key", frame(frame));
        int audioStart = Math.max(0, frame * FRAME_MILLIS - PRE_ROLL_MILLIS);
        assertPacket(audio, "AUDIO " + audioStart + " 20 0 key", opusPacket(30 + audioStart / FRAME_MILLIS % 3, audioStart / FRAME_MILLIS));
    }

    private static List<Packet> packets(Mp4Demuxer demuxer) throws IOException {
        List<Packet> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) packets.add(packet);
        return packets;
    }

    private static int indexOf(byte[] file, byte[] data, int from) {
        int position = from;
        while (!Arrays.equals(file, position, position + data.length, data, 0, data.length)) position++;
        return position;
    }

    private static Mp4Demuxer open(byte[] file) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file));
    }

    private static Mp4Track small(int frames) {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01")).samplesPerChunk(2);
        for (int i = 0; i < frames; i++) track.add(data(40 + i, i), FRAME_MILLIS, 0, i % 3 == 0);
        return track;
    }

    private static Mp4Track smallAudio(int packets) {
        Mp4Track track = new Mp4Track(AUDIO, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(2);
        for (int i = 0; i < packets; i++) track.add(opusPacket(25, 100 + i), FRAME_MILLIS);
        return track;
    }

    /**
     * A video that is large enough for searching in it without an index.
     */
    private static byte[] video(Layout layout) {
        Mp4Track video = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01")).samplesPerChunk(FRAMES_PER_CHUNK);
        Mp4Track audio = new Mp4Track(AUDIO, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk(FRAMES_PER_CHUNK);
        for (int i = 0; i < FRAMES; i++) {
            video.add(frame(i), FRAME_MILLIS, 0, i % KEY_FRAME_DISTANCE == 0);
            audio.add(opusPacket(30 + i % 3, i), FRAME_MILLIS);
        }
        return file(layout, video, audio);
    }

    private static byte[] frame(int number) {
        return data((number % KEY_FRAME_DISTANCE == 0) ? 9000 : 1000 + number, number);
    }

}
