package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Where the samples end up on the timeline. Every packet has 20 milliseconds, and all of its samples have the number of the packet, starting with 1. So 0 is silence.
 */
@Timeout(20)
class AudioTrackTest {

    private static final int FRAMES_PER_MILLI = 48;
    private static final int PACKET_MILLIS = 20;
    /** The decoder gives no samples for a packet with this number. */
    private static final byte BROKEN = -1;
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
     * Recordings have times that are a bit wrong, and following every one of them would be audible.
     */
    @Test
    void inexactTimesNeverMakeGaps() throws IOException {
        long[] times = {0L, 23_000L, 37_000L, 73_000L, 92_000L, 112_000L, 130_000L, 150_000L};
        AudioTrack track = open(IntStream.range(0, times.length).mapToObj(i -> packet(i + 1, times[i], 0L)).toArray(MediaPacket[]::new));
        track.start(0L, 0L);

        assertArrayEquals(samples(1, 20, 2, 20, 3, 20, 4, 20, 5, 20, 6, 20, 7, 20, 8, 20), play(track));
    }

    private static MediaPacket packet(int number, long time, long discardPadding) {
        return new MediaPacket(new byte[]{(byte) number}, 0, 1, time, PACKET_MILLIS * 1000L, discardPadding, true);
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
     * Everything from the current position to the end.
     */
    private static short[] play(AudioTrack track) throws IOException {
        short[] result = new short[2 * 1000 * FRAMES_PER_MILLI];
        int length = 0;
        while (!track.isFinished() || (track.getBuffer().getSize() > 0)) {
            track.fill();
            length += track.getBuffer().read(result, length, result.length - length);
        }
        return Arrays.copyOf(result, length);
    }

    private record PacketMedia(@NotNull List<MediaPacket> packets) implements Media {

        @Override
        @NotNull
        public PacketReader openAudioReader(@NotNull TrackInfo track) {
            return new ListReader(this.packets);
        }

        @Override
        @NotNull
        public AudioDecoder createAudioDecoder(@NotNull TrackInfo track) {
            return new NumberDecoder();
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

        @Override
        public void seek(long time) {
            this.next = 0;
            while ((this.next < (this.packets.size() - 1)) && (this.packets.get(this.next + 1).timestamp() <= time)) this.next++;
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

    private static final class NumberDecoder implements AudioDecoder {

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
            if (packet[offset] == BROKEN) return 0;
            Arrays.fill(output, outputOffset, outputOffset + this.getMaxSamplesPerPacket(), packet[offset]);
            return this.getMaxSamplesPerPacket();
        }

        @Override
        public void reset() {
        }

    }

}
