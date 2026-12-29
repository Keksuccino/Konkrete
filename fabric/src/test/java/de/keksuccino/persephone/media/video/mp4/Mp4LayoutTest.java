package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

    @ParameterizedTest
    @CsvSource({"HEADER_FIRST", "FRAGMENTS"})
    void readsTracksThatAreStoredOneBehindTheOther(Layout layout) throws IOException {
        Mp4Track video = frames(videoTrack().samplesPerChunk((layout == Layout.FRAGMENTS) ? 5 : 1000), 1000);
        Mp4Track audio = new Mp4Track(AUDIO, "soun", TIME_SCALE, opusEntry(2, 0)).samplesPerChunk((layout == Layout.FRAGMENTS) ? 5 : 1000);
        for (int i = 0; i < 1000; i++) audio.add(opusPacket(25, i), FRAME_MILLIS);
        List<byte[]> parts = new ArrayList<>(List.of(fragmentedStart(video, audio)));
        for (int i = 0; i < video.chunkCount(); i++) parts.add(fragment(i, false, video));
        for (int i = 0; i < audio.chunkCount(); i++) parts.add(fragment(i, false, audio));
        Mp4Demuxer demuxer = open((layout == Layout.FRAGMENTS) ? join(parts.toArray(byte[][]::new)) : file(layout, video, audio));

        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 1000; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * FRAME_MILLIS + " 20 0 " + ((i % 10 == 0) ? "key" : "-"), data(100, i));
            for (int i = 0; i < 1000; i++) assertPacket(demuxer.readPacket(), "AUDIO " + i * FRAME_MILLIS + " 20 0 key", opusPacket(25, i));
            assertNull(demuxer.readPacket());
            assertEquals(0, demuxer.seek(0));
        }
        assertEquals(20_000 * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals(15_000 * NANOS_PER_MILLI, demuxer.seek(15_190 * NANOS_PER_MILLI));
        for (int i = 750; i < 1000; i++) assertPacket(demuxer.readPacket(), "VIDEO " + i * FRAME_MILLIS + " 20 0 " + ((i % 10 == 0) ? "key" : "-"), data(100, i));
        // The sound has to be right from the key frame on, so it starts earlier
        assertPacket(demuxer.readPacket(), "AUDIO 14920 20 0 key", opusPacket(25, 746));
    }

    @Test
    void findsTheDataOfAllKindsOfFragments() throws IOException {
        byte[] start = join(fragmentedStart(videoTrack()), fullBox("emsg", 0, 0, data(20, 1)));
        // An absolute position, a size and a duration for all samples, own flags for the first one, and two runs behind each other
        byte[] header = fullBox("tfhd", 0, 0x39, ints(VIDEO), longs(start.length + 8), ints(FRAME_MILLIS, 10, 0x10000));
        byte[] runs = join(fullBox("trun", 0, 0x05, ints(2, 20, 0)), fullBox("trun", 0, 0, ints(1)));
        byte[] first = join(box("mdat", data(20, 9), data(10, 1), data(10, 2), data(10, 3)), box("moof", box("traf", header, runs)));
        // Everything is relative to the box, and the samples have different sizes
        byte[] relativeRun = fullBox("trun", 0, 0x201, ints(2, 8 + 8 + 20 + 28 + 8, 5, 6));
        byte[] second = join(box("moof", box("traf", fullBox("tfhd", 0, 0x020008, ints(VIDEO, 30)), relativeRun)), box("mdat", data(5, 4), data(6, 5)));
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
        int index = 0;
        while (!new String(file, index, 4, StandardCharsets.ISO_8859_1).equals(type)) index++;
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
