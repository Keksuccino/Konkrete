package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import de.keksuccino.persephone.media.video.vorbis.VorbisSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks which parts of the tracks get played at which time.
 */
@Timeout(20)
class Mp4EditListTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int FRAMES = 100;
    private static final int FRAME_MILLIS = 20;
    private static final int KEY_FRAME_DISTANCE = 10;
    private static final int TICKS_PER_PACKET = OPUS_RATE / 1000 * FRAME_MILLIS;
    private static final int PRE_SKIP = 312;

    /**
     * The start of a cut video can only get decoded from the key frame before it on. Everything in front of the start has a negative time.
     */
    @Test
    void cutVideosStartAtTheKeyFrameBeforeTheStart() throws IOException {
        List<byte[]> packets = IntStream.range(0, FRAMES).mapToObj(i -> data(50, i)).toList();
        Mp4Demuxer demuxer = open(cutVideoFile(VideoCodec.AV1, packets, i -> i * FRAME_MILLIS, FRAME_MILLIS, i -> i % KEY_FRAME_DISTANCE == 0, 470, 1000));

        assertEquals(1000 * NANOS_PER_MILLI, demuxer.getDurationNanos());
        assertEquals(0, demuxer.getStartOffsetNanos());
        for (int round = 0; round < 2; round++) {
            for (int i = 20; i < 73; i++) assertPacket(demuxer.readPacket(), "VIDEO " + (i * FRAME_MILLIS - 470) + " 20 0 " + ((i % KEY_FRAME_DISTANCE == 0) ? "key" : "-"), packets.get(i));
            // Only half of the last frame gets shown
            assertPacket(demuxer.readPacket(), "VIDEO 990 10 0 -", packets.get(73));
            assertNull(demuxer.readPacket());
            assertEquals(-70 * NANOS_PER_MILLI, demuxer.findKeyFrame(0));
            assertEquals(-70 * NANOS_PER_MILLI, demuxer.seek((round == 0) ? 0 : Long.MIN_VALUE));
        }
        assertEquals(130 * NANOS_PER_MILLI, demuxer.seek(329 * NANOS_PER_MILLI));
        assertEquals(330 * NANOS_PER_MILLI, demuxer.seek(330 * NANOS_PER_MILLI));
        assertEquals(930 * NANOS_PER_MILLI, demuxer.seek(Long.MAX_VALUE));
    }

    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "FRAGMENTS", "HEADER_AND_FRAGMENTS"})
    void emptyEditsAreADelay(Layout layout) throws IOException {
        Mp4Demuxer demuxer = open(file(layout, video().trackBoxes(edits(300, -1, FRAMES * FRAME_MILLIS, 0)), audio(0).trackBoxes(edits(100, -1, FRAMES * FRAME_MILLIS, 0))));

        assertEquals(0, demuxer.getStartOffsetNanos());
        List<Packet> packets = packets(demuxer);
        assertEquals(2 * FRAMES, packets.size());
        assertPacket(packets.get(0), "VIDEO 300 20 0 key", data(50, 0));
        assertPacket(packets.get(1), "AUDIO 100 20 0 key", opusPacket(30, 0));
        assertEquals(2300 * NANOS_PER_MILLI, demuxer.findDurationNanos());
        assertEquals(300 * NANOS_PER_MILLI, demuxer.seek(0));
        assertEquals(700 * NANOS_PER_MILLI, demuxer.seek(899 * NANOS_PER_MILLI));
        // 80 ms earlier, so the sound is right from the key frame on
        assertPacket(sound(demuxer).get(0), "AUDIO 620 20 0 key", opusPacket(30, 26));
    }

    /**
     * The codecs need every frame, so the ones between two parts are still there, but nobody can see them. Audio only needs the last 80 ms, also completely cut off, so the decoder doesn't go on with what is
     * left of the part before.
     */
    @Test
    void skipsEverythingBetweenTwoParts() throws IOException {
        Mp4Track audio = audio(0).trackBoxes(edits(200, 0, 300, 1010 * OPUS_RATE / 1000));
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, video().trackBoxes(edits(200, 0, 300, 1010)), audio));

        assertEquals(500 * NANOS_PER_MILLI, demuxer.getDurationNanos());
        List<Packet> packets = packets(demuxer);
        List<Packet> video = packets.stream().filter(Packet::isVideo).toList();
        assertEquals(66, video.size());
        for (int i = 0; i < video.size(); i++) {
            int time = i * FRAME_MILLIS;
            long expected = (time < 200) ? time : Math.max(200, time - 810);
            assertEquals(expected * NANOS_PER_MILLI, video.get(i).timestampNanos());
        }
        List<Packet> sound = packets.stream().filter(packet -> !packet.isVideo()).toList();
        assertPacket(sound.get(9), "AUDIO 180 20 0 key", opusPacket(30, 9));
        for (int i = 0; i < 4; i++) assertPacket(sound.get(10 + i), "AUDIO " + (110 + (i * 20)) + " 20 -20000000 key", opusPacket(30, 46 + i));
        // The first 10 ms of the second part aren't audible
        assertPacket(sound.get(14), "AUDIO 190 20 -10000000 key", opusPacket(30, 50));
        assertPacket(last(sound), "AUDIO 490 20 10000000 key", opusPacket(30, 65));
        assertEquals(30, sound.size());
        assertEquals(390 * NANOS_PER_MILLI, demuxer.seek(450 * NANOS_PER_MILLI));
        // The frame at 200 ms depends on the last key frame before the second part
        assertEquals(200 * NANOS_PER_MILLI, demuxer.seek(200 * NANOS_PER_MILLI));
        assertArrayEquals(data(50, 50), packets(demuxer).stream().filter(Packet::isVideo).findFirst().orElseThrow().data());
        assertEquals(0, demuxer.seek(199 * NANOS_PER_MILLI));
    }

    /**
     * Lists that repeat something or jump back would need packets several times. Playing everything once is the best alternative.
     */
    @ParameterizedTest
    @CsvSource({
            // Durations and starts of two edits, then the first packet, its time, the number of packets, and the duration
            "400, 200, 400, 200, 10, 0, 20, 400",
            "400, 800, 200, 200, 10, 0, 50, 1000",
            // The second edit goes on where the first one ends
            "400, 200, 600, 600, 10, 0, 50, 1000",
            // Edits without a duration don't play anything
            "0, 800, 600, 400, 20, 0, 30, 600"})
    void playsEverythingOnce(int duration1, int start1, int duration2, int start2, int firstPacket, int time, int count, int duration) throws IOException {
        Mp4Demuxer demuxer = open(file(Layout.HEADER_FIRST, video().trackBoxes(edits(duration1, start1, duration2, start2))));
        List<Packet> packets = packets(demuxer);
        assertPacket(packets.get(0), "VIDEO " + time + " 20 0 key", data(50, firstPacket));
        for (int i = 1; i < packets.size(); i++) assertEquals(FRAME_MILLIS * NANOS_PER_MILLI, packets.get(i).timestampNanos() - packets.get(i - 1).timestampNanos());
        assertEquals(count, packets.size());
        assertEquals(duration * NANOS_PER_MILLI, demuxer.getDurationNanos());
    }

    /**
     * Without an edit list, the setup data of the codec tells which part of the start isn't real. With one, it only counts what the list says.
     */
    @ParameterizedTest
    @CsvSource({"HEADER_FIRST, false", "HEADER_FIRST, true", "FRAGMENTS, false", "FRAGMENTS, true"})
    void leavesOutWhatTheEncoderAddedAtTheStart(Layout layout, boolean editList) throws IOException {
        Mp4Track audio = audio(PRE_SKIP).trackBoxes(editList ? edits(FRAMES * FRAME_MILLIS - 7, PRE_SKIP) : NOTHING);
        Mp4Demuxer demuxer = open(file(layout, video(), audio));

        assertEquals(6_500_000, demuxer.getAudioTrack().codecDelayNanos());
        List<Packet> sound = sound(demuxer);
        assertEquals(FRAMES, sound.size());
        assertEquals(-6_500_000, sound.get(0).timestampNanos());
        assertEquals(0, sound.get(0).discardPaddingNanos());
        assertEquals(20 * NANOS_PER_MILLI - 6_500_000, sound.get(1).timestampNanos());
        assertEquals(0, last(sound).discardPaddingNanos());
    }

    /**
     * Encoders always need a full packet at the end, so the last ones are longer than the audio.
     */
    @ParameterizedTest
    @EnumSource(names = {"HEADER_FIRST", "FRAGMENTS"})
    void cutsOffTheEndOfTheAudio(Layout layout) throws IOException {
        // The last sample is only 5 ms long
        Mp4Track shortSample = new Mp4Track(AUDIO, "soun", OPUS_RATE, opusEntry(2, 0));
        for (int i = 0; i < 3; i++) shortSample.add(opusPacket(30, i), (i < 2) ? TICKS_PER_PACKET : TICKS_PER_PACKET / 4);
        List<Packet> sound = sound(open(file(layout, video(), shortSample)));
        assertPacket(sound.get(1), "AUDIO 20 20 0 key", opusPacket(30, 1));
        assertPacket(sound.get(2), "AUDIO 40 20 15000000 key", opusPacket(30, 2));

        // The end is in the packet before, so nothing of the last one is audible
        if (layout == Layout.FRAGMENTS) return;
        Mp4Track cut = audio(0).trackBoxes(edits(1975, 0));
        sound = sound(open(file(layout, video(), cut)));
        assertPacket(last(sound), "AUDIO 1960 20 5000000 key", opusPacket(30, 98));
    }

    /**
     * Some programs subtract the difference between the last packet and its sample twice.
     */
    @Test
    void doesNotCutTheEndOfVorbisTwice() throws IOException {
        byte[] setupData = VorbisSample.codecPrivate();
        Mp4Track audio = new Mp4Track(AUDIO, "soun", TIME_SCALE, audioEntry("mp4a", 2, OPUS_RATE, elementaryStream(CodecSetup.VORBIS_OBJECT_TYPE, setupData)));
        List<byte[]> packets = VorbisSample.packets();
        for (int i = 0; i < packets.size(); i++) audio.add(packets.get(i), (i < packets.size() - 1) ? 21 : 10);
        List<Packet> sound = sound(open(file(Layout.HEADER_FIRST, video(), audio.trackBoxes(edits((packets.size() - 1) * 21 + 10 - 11, 0)))));
        assertEquals(packets.size(), sound.size());
        assertEquals(last(sound).durationNanos() - 10 * NANOS_PER_MILLI, last(sound).discardPaddingNanos());
    }

    private static List<Packet> packets(Mp4Demuxer demuxer) throws IOException {
        List<Packet> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) packets.add(packet);
        return packets;
    }

    private static Packet last(List<Packet> packets) {
        return packets.get(packets.size() - 1);
    }

    private static List<Packet> sound(Mp4Demuxer demuxer) throws IOException {
        return packets(demuxer).stream().filter(packet -> !packet.isVideo()).toList();
    }

    private static Mp4Track video() {
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01"));
        for (int i = 0; i < FRAMES; i++) track.add(data(50, i), FRAME_MILLIS, 0, i % KEY_FRAME_DISTANCE == 0);
        return track;
    }

    private static Mp4Track audio(int preSkip) {
        Mp4Track track = new Mp4Track(AUDIO, "soun", OPUS_RATE, opusEntry(2, preSkip));
        for (int i = 0; i < FRAMES; i++) track.add(opusPacket(30, i), TICKS_PER_PACKET);
        return track;
    }

    private static Mp4Demuxer open(byte[] file) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file));
    }

}
