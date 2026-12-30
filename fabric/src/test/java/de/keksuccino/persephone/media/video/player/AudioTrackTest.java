package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.mp3.Mp3Decoder;
import de.keksuccino.persephone.media.video.mp3.Mp3Sample;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Where the samples end up on the timeline. Packets normally have 20 milliseconds, and all of their samples have the number of the packet, starting with 1. So 0 is silence.
 */
@Timeout(20)
class AudioTrackTest {

    private static final int FRAMES_PER_MILLI = 48;
    private static final int PACKET_MILLIS = 20;
    /** The decoder gives no samples for a packet with this number. */
    private static final byte BROKEN = -1;
    private static final int RESET = 0;
    private static final int MP3_FRAME_LENGTH = 1152;
    /** How long it takes until no frame needs anything from the time of the missing ones. */
    private static final int MP3_FRAMES_UNTIL_EXACT = 4;
    private static final TrackInfo INFO = new TrackInfo(1L, TrackType.AUDIO, "Test", null, null, Set.of(), null);

    /**
     * Joined files have packets in the middle that only end with silence because the first file was over there. The packets after them have the time where the rest ends.
     */
    @Test
    void whatGetsCutOffLeavesNoGap() throws IOException {
        AudioTrack track = open(packet(1, 0L, 0L), packet(2, 20_000L, 13_000L), packet(3, 27_000L, 0L), packet(4, 47_000L, 0L));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 2, 7, 3, 20, 4, 20), play(track));
        assertEquals(67_000L, track.getEnd());
    }

    /**
     * The parts of a cut MP4 file rarely begin with a new packet. What the decoder needs before them is completely cut off, and its time overlaps with the end of the part before.
     */
    @Test
    void thePartsOfACutFileFollowEachOtherWithoutAGap() throws IOException {
        AudioTrack track = open(packet(1, 0L, 0L), packet(2, 20_000L, 13_000L), packet(3, -1000L, -20_000L), packet(4, 19_000L, -8000L), packet(5, 39_000L, 0L));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 2, 7, 4, 12, 5, 20), play(track));
        assertEquals(59_000L, track.getEnd());
    }

    /**
     * Audio with a real delay keeps it. A small one gets ignored, but then for the whole file, no matter where playback starts.
     *
     * @param start When the audio starts in the file, in milliseconds.
     * @param delay How much of that can get heard.
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "30, 0", "50, 0", "51, 51", "300, 300"})
    void theStartMovesTheWholeAudio(int start, int delay) throws IOException {
        AudioTrack track = open(IntStream.range(0, 50).mapToObj(i -> packet(i + 1, (start + (i * PACKET_MILLIS)) * 1000L, 0L)).toArray(MediaPacket[]::new));
        track.start(0L, 0L);
        short[] all = play(track);
        long end = track.getEnd();

        assertEquals((delay + (50 * PACKET_MILLIS)) * FRAMES_PER_MILLI, all.length);
        assertEquals((delay == 0) ? 1 : 0, all[0]);
        assertEquals(1, all[delay * FRAMES_PER_MILLI]);
        track.start(0L, 500_000L);
        assertArrayEquals(Arrays.copyOfRange(all, 500 * FRAMES_PER_MILLI, all.length), play(track));
        assertEquals(end, track.getEnd());
    }

    /**
     * Everything after a broken packet has to stay in sync with the video, also if its start is broken too, so nobody knows how long it was.
     */
    @ParameterizedTest
    @CsvSource({"20000, 0, 20", "0, 0, 13", "20000, 7000, 13"})
    void brokenPacketsGetReplacedWithSilence(long duration, long discardPadding, int silence) throws IOException {
        MediaPacket broken = new MediaPacket(new byte[]{BROKEN}, 0, 1, 20_000L, duration, discardPadding, true);
        long next = (PACKET_MILLIS + silence) * 1000L;
        AudioTrack track = open(packet(1, 0L, 0L), broken, packet(3, next, 0L), packet(4, next + 20_000L, 0L));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 0, silence, 3, 20, 4, 20), play(track));
    }

    @Test
    void packetsThatAreMissingInTheFileGetReplacedWithSilence() throws IOException {
        // The times are rounded, so they are never exact
        AudioTrack track = open(packet(1, 0L, 0L), packet(2, 20_000L, 0L), packet(3, 61_000L, 0L), packet(4, 80_000L, 0L), packet(5, 140_000L, 0L));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 2, 20, 0, 21, 3, 20, 4, 20, 0, 39, 5, 20), play(track));

        // The times are wrong since the second packet, but that's no reason to miss the gap
        track = open(packet(1, 0L, 0L), packet(2, 32_000L, 0L), packet(3, 72_000L, 0L));
        track.start(0L, 0L);
        assertArrayEquals(samples(1, 20, 2, 20, 0, 32, 3, 20), play(track));
    }

    /**
     * Decoders need the packets before, so they must know when one is missing.
     */
    @Test
    void theDecoderStartsAgainBehindMissingPackets() throws IOException {
        PacketMedia media = new PacketMedia(List.of(packet(1, 0L, 0L), packet(2, 20_000L, 0L), packet(3, 61_000L, 0L), packet(4, 80_000L, 0L), packet(5, 165_000L, 0L), packet(6, 185_000L, 0L)));
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        track.start(0L, 0L);
        play(track);

        assertEquals(List.of(RESET, 1, 2, RESET, 3, 4, RESET, 5, 6), media.decoderCalls());
    }

    /**
     * MP4 files only have durations, so what is missing makes the packet before it longer. That also has to work after a seek, and for two gaps with a single packet between them.
     */
    @Test
    void gapsCanBeAPartOfTheDurationOfThePacketBefore() throws IOException {
        PacketMedia media = new PacketMedia(List.of(packet(1, 0L, 0L), packet(2, 20_000L, 60_000L, PACKET_MILLIS), packet(3, 80_000L, 40_000L, PACKET_MILLIS), packet(4, 120_000L, 0L), packet(5, 140_000L, 0L)));
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        for (long start : new long[]{0L, 20_000L}) {
            media.decoderCalls().clear();
            track.start(0L, start);
            assertArrayEquals((start == 0L) ? samples(1, 20, 2, 20, 0, 40, 3, 20, 0, 20, 4, 20, 5, 20) : samples(2, 20, 0, 40, 3, 20, 0, 20, 4, 20, 5, 20), play(track));
            assertEquals(List.of(RESET, 1, 2, RESET, 3, RESET, 4, 5), media.decoderCalls());
        }
    }

    /**
     * What is missing isn't a multiple of anything then, but the times of such files are good enough to notice it anyway.
     */
    @Test
    void gapsBetweenPacketsWithDifferentLengthsAreFoundToo() throws IOException {
        PacketMedia media = new PacketMedia(List.of(packet(1, -2000L, 3000L, 3), packet(2, 1000L, 13_000L, 13), packet(3, 15_000L, 20_000L, 20), packet(4, 58_000L, 13_000L, 13), packet(5, 73_000L, 3000L, 3), packet(6, 76_000L, 3000L, 3)));
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        track.start(0L, 0L);
        play(track);

        assertEquals(List.of(RESET, 1, 2, 3, RESET, 4, 5, 6), media.decoderCalls());
    }

    /**
     * The player always has a second of sound in advance. Everything that gets read before it's needed makes the video wait.
     */
    @Test
    void longBrokenPartsDoNotGetReadInAdvance() throws IOException {
        List<MediaPacket> packets = new ArrayList<>();
        for (int i = 0; i < 1000; i++) packets.add(((i == 0) || (i >= 900)) ? packet(i % 100, i * 20_000L, 0L) : new MediaPacket(new byte[]{BROKEN}, 0, 1, i * 20_000L, 20_000L, 0L, true));
        PacketMedia media = new PacketMedia(packets);
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        track.start(0L, 0L);
        short[] sound = new short[20_000 * FRAMES_PER_MILLI];
        for (int millis = 0; millis < 20_000; millis += 20) {
            while (track.fill());
            int read = media.decoderCalls().size() * PACKET_MILLIS;
            assertTrue(read <= millis + 1300, "Already read " + read + " ms at " + millis + " ms");
            assertEquals(20 * FRAMES_PER_MILLI, track.getBuffer().read(sound, millis * FRAMES_PER_MILLI, 20 * FRAMES_PER_MILLI));
        }
        // Everything behind the broken part is still at the right time
        for (int i = 0; i < 1000; i++) assertEquals((i >= 900) ? (i % 100) : 0, sound[(i * 20 * FRAMES_PER_MILLI) + 7], "Packet " + i);
    }

    @Test
    void aBrokenPacketWithAWrongTimeOnlyLosesItself() throws IOException {
        AudioTrack track = open(packet(1, 0L, 0L), new MediaPacket(new byte[]{BROKEN}, 0, 1, 30_000_000L, 20_000L, 0L, true), packet(3, 40_000L, 0L), packet(4, 60_000L, 0L));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 0, 20, 3, 20, 4, 20), play(track));
    }

    /**
     * Empty packets tell that there is no sound before their time. The sound behind the pause and the next loop have to start exactly in time.
     */
    @Test
    void pausesAreSilentWithoutWaitingForTheirEnd() throws IOException {
        List<MediaPacket> packets = new ArrayList<>(List.of(packet(1, 0L, 0L), packet(2, 20_000L, 0L)));
        for (int time = 100; time < 1800; time += 40) packets.add(new MediaPacket(new byte[0], 0, 0, time * 1000L, 0L, 0L, true));
        packets.add(packet(3, 1_803_000L, 0L));
        packets.add(new MediaPacket(new byte[0], 0, 0, 1_900_000L, 0L, 0L, true));
        PacketMedia media = new PacketMedia(packets);
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        track.start(0L, 0L);
        while (track.fill());
        // The buffer is full, so nobody asked for the sound behind the pause yet
        assertEquals(List.of(RESET, 1, 2, RESET), media.decoderCalls());
        assertArrayEquals(samples(1, 20, 2, 20, 0, 1763, 3, 20, 0, 77), play(track));
        assertEquals(1_823_000L, track.getEnd());

        track.endLoop(1_950_000L);
        track.startNextLoop(1_950_000L);
        assertArrayEquals(Arrays.copyOf(samples(0, 50, 1, 20, 2, 20, 0, 1763), 90 * FRAMES_PER_MILLI), Arrays.copyOf(play(track), 90 * FRAMES_PER_MILLI));
        // Behind the last sound, there is nothing to find anymore
        track.start(0L, 1_850_000L);
        assertArrayEquals(samples(0, 50), play(track));
        // Behind the last pause, the real end of the sound still has to get found
        packets.add(new MediaPacket(new byte[0], 0, 0, 2_200_000L, 0L, 0L, true));
        track = new AudioTrack(new PacketMedia(packets), INFO, new Object());
        track.start(0L, 2_500_000L);
        assertEquals(0, play(track).length);
        assertEquals(1_823_000L, track.getEnd());
    }

    /**
     * MP3 frames contain a part of the data of the ones behind them. Without the missing ones, the decoder must not use what is left of older frames, that's noise with several times the real level.
     */
    @Test
    void soundBehindMissingMp3PacketsIsNeverTooLoud() throws IOException {
        List<byte[]> frames = Mp3Sample.MPEG1.packets();
        short[] complete = playMp3(frames, 0, 0);
        for (int count = 1; count <= 2; count++) {
            for (int first = 1; first < frames.size() - count; first++) {
                short[] sound = playMp3(frames, first, count);
                assertEquals(complete.length, sound.length);
                for (int i = 0; i < sound.length; i++) {
                    int packet = i / Mp3Sample.MPEG1.channels / MP3_FRAME_LENGTH;
                    if (packet < first) assertEquals(complete[i], sound[i], "Sample " + i + " without packet " + first);
                    if (packet >= first + count + MP3_FRAMES_UNTIL_EXACT) assertEquals(complete[i], sound[i], "Sample " + i + " without packet " + first);
                }
                assertTrue(findPeak(sound) <= findPeak(complete) * 1.1D, "Peak of " + findPeak(sound) + " instead of " + findPeak(complete) + " without packet " + first);
            }
        }
    }

    private static short[] playMp3(List<byte[]> frames, int firstMissing, int missing) throws IOException {
        double length = MP3_FRAME_LENGTH * 1_000_000.0D / Mp3Sample.MPEG1.sampleRate;
        List<MediaPacket> packets = IntStream.range(0, frames.size()).filter(i -> (i < firstMissing) || (i >= (firstMissing + missing))).mapToObj(i -> new MediaPacket(frames.get(i), 0, frames.get(i).length, Math.round(i * length), Math.round(length), 0L, true)).toList();
        AudioTrack track = new AudioTrack(new PacketMedia(packets, new ArrayList<>(), new Mp3Decoder(Mp3Sample.MPEG1.sampleRate, Mp3Sample.MPEG1.channels)), INFO, new Object());
        track.start(0L, 0L);
        return play(track);
    }

    private static int findPeak(short[] samples) {
        int peak = 0;
        for (short sample : samples) peak = Math.max(peak, Math.abs(sample));
        return peak;
    }

    /**
     * Recordings have times that are a bit wrong, and following every one of them would be audible.
     */
    @Test
    void inexactTimesNeverMakeGaps() throws IOException {
        long[] times = {0L, 23_000L, 37_000L, 73_000L, 92_000L, 112_000L, 130_000L, 150_000L};
        PacketMedia media = new PacketMedia(IntStream.range(0, times.length).mapToObj(i -> packet(i + 1, times[i], 0L)).toList());
        AudioTrack track = new AudioTrack(media, INFO, new Object());
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 2, 20, 3, 20, 4, 20, 5, 20, 6, 20, 7, 20, 8, 20), play(track));
        assertEquals(List.of(RESET, 1, 2, 3, 4, 5, 6, 7, 8), media.decoderCalls());
    }

    private static MediaPacket packet(int number, long time, long discardPadding) {
        return new MediaPacket(new byte[]{(byte) number, PACKET_MILLIS}, 0, 2, time, PACKET_MILLIS * 1000L, discardPadding, true);
    }

    /**
     * @param duration What the file says.
     * @param millis How much sound really is in the packet.
     */
    private static MediaPacket packet(int number, long time, long duration, int millis) {
        return new MediaPacket(new byte[]{(byte) number, (byte) millis}, 0, 2, time, duration, 0L, true);
    }

    private static AudioTrack open(MediaPacket... packets) throws IOException {
        return new AudioTrack(new PacketMedia(List.of(packets)), INFO, new Object());
    }

    /**
     * @param parts Pairs of a value and how many milliseconds it lasts.
     */
    private static short[] samples(int... parts) {
        short[] result = new short[0];
        for (int i = 0; i < parts.length; i += 2) {
            int start = result.length;
            result = Arrays.copyOf(result, start + (parts[i + 1] * FRAMES_PER_MILLI));
            Arrays.fill(result, start, result.length, (short) parts[i]);
        }
        return result;
    }

    /**
     * Everything from the current position to the end, which has to be less than 2 seconds away.
     */
    private static short[] play(AudioTrack track) throws IOException {
        int channels = track.getBuffer().getChannels();
        short[] result = new short[2 * 1000 * FRAMES_PER_MILLI * channels];
        int length = 0;
        while (!track.isFinished() || (track.getBuffer().getSize() > 0)) {
            track.fill();
            length += track.getBuffer().read(result, length, (result.length / channels) - length);
            assertTrue(length < (result.length / channels), "The sound doesn't end");
        }
        return Arrays.copyOf(result, length * channels);
    }

    /**
     * @param decoderCalls The numbers of all packets that the {@link NumberDecoder} got, and {@link #RESET}.
     */
    private record PacketMedia(@NotNull List<MediaPacket> packets, @NotNull List<Integer> decoderCalls, @NotNull AudioDecoder decoder) implements Media {

        private PacketMedia(@NotNull List<MediaPacket> packets) {
            this(packets, new ArrayList<>());
        }

        private PacketMedia(@NotNull List<MediaPacket> packets, @NotNull List<Integer> decoderCalls) {
            this(packets, decoderCalls, new NumberDecoder(decoderCalls));
        }

        @Override
        @NotNull
        public PacketReader openAudioReader(@NotNull TrackInfo track) {
            return new ListReader(this.packets);
        }

        @Override
        @NotNull
        public AudioDecoder createAudioDecoder(@NotNull TrackInfo track) {
            return this.decoder;
        }

        @Override
        public long getAudioPreRoll(@NotNull TrackInfo track) {
            return 0L;
        }

        @Override
        @NotNull
        public MediaInfo getInfo() {
            throw new UnsupportedOperationException();
        }

        @Override
        @NotNull
        public PacketReader openVideoReader() {
            throw new UnsupportedOperationException();
        }

        @Override
        @NotNull
        public VideoDecoder createPictureDecoder() {
            throw new UnsupportedOperationException();
        }

        @Override
        @NotNull
        public List<Chapter> readChapters() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean hasMissingChapters() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }

    }

    private static final class ListReader implements PacketReader {

        private final List<MediaPacket> packets;
        private int next;

        private ListReader(List<MediaPacket> packets) {
            this.packets = packets;
        }

        @Override
        @Nullable
        public MediaPacket read() {
            return (this.next < this.packets.size()) ? this.packets.get(this.next++) : null;
        }

        /**
         * Goes to the last packet with sound, like the reader of MP4 files.
         */
        @Override
        public void seek(long time) {
            this.next = 0;
            for (int i = 1; (i < this.packets.size()) && (this.packets.get(i).timestamp() <= time); i++) {
                if (this.packets.get(i).size() > 0) this.next = i;
            }
        }

        @Override
        public long findKeyFrame(long time) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long findEnd() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }

    }

    private record NumberDecoder(@NotNull List<Integer> calls) implements AudioDecoder {

        @Override
        public int getChannels() {
            return 1;
        }

        @Override
        public int getSampleRate() {
            return FRAMES_PER_MILLI * 1000;
        }

        @Override
        public int getMaxSamplesPerPacket() {
            return PACKET_MILLIS * FRAMES_PER_MILLI;
        }

        @Override
        public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
            this.calls.add((int) packet[offset]);
            if (packet[offset] == BROKEN) return 0;
            int samples = packet[offset + 1] * FRAMES_PER_MILLI;
            Arrays.fill(output, outputOffset, outputOffset + samples, packet[offset]);
            return samples;
        }

        @Override
        public void reset() {
            this.calls.add(RESET);
        }

    }

}
