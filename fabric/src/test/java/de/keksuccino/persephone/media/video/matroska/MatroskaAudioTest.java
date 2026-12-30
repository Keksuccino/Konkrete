package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.vorbis.VorbisDecoder;
import de.keksuccino.persephone.media.video.vorbis.VorbisSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static de.keksuccino.persephone.media.video.container.PacketAssertions.*;
import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The times of audio packets. Blocks only have one time, rounded to milliseconds, no matter how many packets they contain.
 */
@Timeout(20)
class MatroskaAudioTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int KEY_FRAME_MILLIS = 2000;
    private static final int KEY_FRAMES = 10;
    private static final int LACED_PACKETS = 8;

    // The first byte of Opus packets with one frame
    private static final byte OPUS_2_5_MS = (byte) 0xE0;
    private static final byte OPUS_20_MS = (byte) 0xF8;
    private static final byte OPUS_60_MS = 0x18;

    @Test
    void opusPacketsTellTheirLengthThemselves() throws IOException {
        // The file says something else, which is only the average
        byte[] duration = number(ElementIds.DEFAULT_DURATION, 7 * NANOS_PER_MILLI);
        byte[] broken = {(byte) 0xFB, 0};
        MatroskaDemuxer demuxer = open(track(AUDIO, 2, "A_OPUS", duration, number(ElementIds.CODEC_DELAY, 6 * NANOS_PER_MILLI)),
                cluster(0, lacedBlock(AUDIO, 0, List.of(new byte[]{OPUS_20_MS, 1}, new byte[]{OPUS_60_MS, 2}, broken, new byte[]{OPUS_2_5_MS, 3}, new byte[]{OPUS_20_MS, 4})), simpleBlock(AUDIO, 103, true, new byte[]{OPUS_60_MS, 5})));

        List<Long> times = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) times.addAll(List.of(packet.timestampNanos() / 1000, packet.durationNanos() / 1000));
        assertEquals(List.of(-6000L, 20_000L, 14_000L, 60_000L, 74_000L, 0L, 74_000L, 2500L, 76_500L, 20_000L, 97_000L, 60_000L), times);
        // The end of the last packet
        assertEquals(157 * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    @Test
    void theDiscardedPartOfTheLastPacketIsNotPartOfTheVideo() throws IOException {
        byte[] last = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(AUDIO, 20, 0, new byte[]{OPUS_20_MS, 2})), element(ElementIds.DISCARD_PADDING, ByteBuffer.allocate(8).putLong(13 * NANOS_PER_MILLI).array()));
        MatroskaDemuxer demuxer = open(track(AUDIO, 2, "A_OPUS"), cluster(0, simpleBlock(AUDIO, 0, true, new byte[]{OPUS_20_MS, 1}), last));

        assertPacket(demuxer.readPacket(), "AUDIO 0 20 0 key", new byte[]{OPUS_20_MS, 1});
        assertPacket(demuxer.readPacket(), "AUDIO 20 20 13000000 key", new byte[]{OPUS_20_MS, 2});
        assertEquals(27 * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    /**
     * A negative padding is at the start of the block (RFC 9559, section 5.1.3.5.7).
     */
    @Test
    void theDiscardedPartOfABlockWithSeveralPacketsIsAtItsStartOrEnd() throws IOException {
        for (int padding : new int[]{13, -13}) {
            byte[] frames = {2, 2, 2, OPUS_20_MS, 1, OPUS_20_MS, 2, OPUS_20_MS, 3};
            byte[] block = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(AUDIO, 0, 0x02, frames)), element(ElementIds.DISCARD_PADDING, ByteBuffer.allocate(8).putLong(padding * NANOS_PER_MILLI).array()));
            MatroskaDemuxer demuxer = open(track(AUDIO, 2, "A_OPUS"), cluster(0, block));

            List<Long> paddings = readAudio(demuxer).stream().map(packet -> packet.discardPaddingNanos() / NANOS_PER_MILLI).toList();
            assertEquals((padding > 0) ? List.of(0L, 0L, 13L) : List.of(-13L, 0L, 0L), paddings);
        }
    }

    /**
     * Vorbis packets have different lengths that also depend on the packet before. The times have to be the ones of the samples that come out of the decoder.
     */
    @Test
    void timesInsideOfVorbisBlocksFitToTheSamples() throws IOException {
        VorbisTrack vorbis = new VorbisTrack();
        List<Packet> packets = readAudio(new MatroskaDemuxer(new ArrayByteSource(vorbis.file(LACED_PACKETS))));

        assertEquals(vorbis.packets.size(), packets.size());
        for (int i = 0; i < packets.size(); i++) {
            Packet packet = packets.get(i);
            assertArrayEquals(vorbis.packets.get(i), Arrays.copyOfRange(packet.data(), packet.offset(), packet.offset() + packet.size()));
            assertEquals(vorbis.toNanos(vorbis.starts[i]), packet.timestampNanos(), NANOS_PER_MILLI / 2.0, "Packet " + i);
            if (i > 0) assertEquals(vorbis.toNanos(vorbis.starts[i + 1] - vorbis.starts[i]), packet.durationNanos(), 1.0);
            // No gaps inside of a block
            if (i % LACED_PACKETS != 0) assertEquals(packets.get(i - 1).timestampNanos() + packets.get(i - 1).durationNanos(), packet.timestampNanos());
        }
    }

    /**
     * Reading from a key frame on has to give the same packets with the same times, and the audio has to start early enough, even though its blocks are stored before the video that belongs to them.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, LACED_PACKETS})
    void audioStartsBeforeTheTargetOfASeekWithExactTimes(int packetsPerBlock) throws IOException {
        byte[] file = new VorbisTrack().file(packetsPerBlock);
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file));
        List<String> all = new ArrayList<>();
        readAudio(demuxer).forEach(packet -> all.add(describe(packet) + packet.timestampNanos() + packet.durationNanos()));
        for (boolean video : new boolean[]{true, false}) {
            if (!video) demuxer.selectTracks(demuxer.getAudioTrack().track());
            for (int time = 0; time < KEY_FRAMES * KEY_FRAME_MILLIS; time += 333) {
                int expected = video ? time / KEY_FRAME_MILLIS * KEY_FRAME_MILLIS : time;
                assertEquals(expected * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI));
                List<Packet> packets = readAudio(demuxer);
                long start = packets.get(0).timestampNanos() / NANOS_PER_MILLI;
                assertTrue(start <= Math.max(0, expected - 300), "seek to " + time + " starts at " + start);
                // Not much more than needed gets read
                assertTrue(start >= expected - 1100, "seek to " + time + " starts at " + start);
                List<String> descriptions = packets.stream().map(packet -> describe(packet) + packet.timestampNanos() + packet.durationNanos()).toList();
                assertEquals(all.subList(all.size() - descriptions.size(), all.size()), descriptions);
            }
        }
    }

    /**
     * The first block after a seek normally only helps to find the exact times of the next one, but not if it's the first one at all.
     */
    @Test
    void audioThatStartsLaterLosesNothingAfterASeek() throws IOException {
        VorbisTrack vorbis = new VorbisTrack();
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), vorbis.track());
        byte[] audio = cluster(5000, simpleBlock(VIDEO, 0, true, data(9, 3)), lacedBlock(AUDIO, 100, vorbis.packets.subList(0, 5)));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(tracks, cluster(0, simpleBlock(VIDEO, 0, true, data(9, 1))), cluster(3000, simpleBlock(VIDEO, 0, true, data(9, 2))), audio)));

        List<String> all = readAll(demuxer);
        assertEquals(8, all.size());
        demuxer.seek(5000 * NANOS_PER_MILLI);
        assertEquals(all.subList(2, 8), readAll(demuxer));
    }

    /**
     * The reader only gets the audio, which has a pause from 4 to 30 seconds and ends 8 seconds before the video. Nobody wants to wait for the download of the rest of the file just to find that out.
     */
    @Test
    void pausesNeedNothingFromTheRestOfTheFile() throws IOException {
        List<byte[]> segment = new ArrayList<>(List.of(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, "A_OPUS"))));
        for (int second = 0; second < 40; second++) {
            List<byte[]> blocks = new ArrayList<>();
            boolean sound = (second < 4) || ((second >= 30) && (second < 32));
            for (int time = 0; time < 1000; time += 20) {
                if (time % 100 == 0) blocks.add(simpleBlock(VIDEO, time, time == 0, data(200, second)));
                if (sound) blocks.add(simpleBlock(AUDIO, time, true, new byte[]{OPUS_20_MS, (byte) second}));
            }
            segment.add(cluster(second * 1000L, blocks.toArray(byte[][]::new)));
        }
        byte[] file = file(segment.toArray(byte[][]::new));
        int[] ends = new int[40];
        for (int second = 39, end = file.length; second >= 0; second--) {
            ends[second] = end;
            end -= segment.get(second + 1).length;
        }

        assertPausesAreFoundEarly(file, ends, MatroskaDemuxer::new);
    }

    @Test
    void brokenVorbisHeadersOnlyMakeTheTimesLessExact() throws IOException {
        byte[] block = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(AUDIO, 0, 0x02, new byte[]{1, 1, 5, 6, 7})), number(ElementIds.BLOCK_DURATION, 30));
        MatroskaDemuxer demuxer = open(track(AUDIO, 2, "A_VORBIS", element(ElementIds.CODEC_PRIVATE, data(50, 1))), cluster(0, block));

        assertPacket(demuxer.readPacket(), "AUDIO 0 15 0 key", new byte[]{5});
        assertPacket(demuxer.readPacket(), "AUDIO 15 15 0 key", new byte[]{6, 7});
    }

    private static MatroskaDemuxer open(byte[] audioTrack, byte[] cluster) throws IOException {
        return new MatroskaDemuxer(new ArrayByteSource(file(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), audioTrack), cluster)));
    }

    private static List<Packet> readAudio(MatroskaDemuxer demuxer) throws IOException {
        List<Packet> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            if (!packet.isVideo()) packets.add(packet);
        }
        return packets;
    }

    /**
     * Repeats a short sound until it's as long as the video.
     */
    private static final class VorbisTrack {

        private final List<byte[]> packets = new ArrayList<>();
        /** The first sample of every packet, and the end of the last one. */
        private final long[] starts;

        private VorbisTrack() throws VideoFormatException {
            VorbisDecoder decoder = new VorbisDecoder(VorbisSample.codecPrivate());
            short[] samples = new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
            List<Long> starts = new ArrayList<>(List.of(0L));
            while (starts.get(starts.size() - 1) < (long) KEY_FRAMES * KEY_FRAME_MILLIS * VorbisSample.SAMPLE_RATE / 1000) {
                for (byte[] packet : VorbisSample.packets()) {
                    this.packets.add(packet);
                    int count = decoder.decode(packet, 0, packet.length, samples, 0);
                    // The first packet has no samples, but files count it like this too
                    starts.add(starts.get(starts.size() - 1) + ((this.packets.size() == 1) ? 128 : count));
                }
            }
            this.starts = starts.stream().mapToLong(Long::longValue).toArray();
        }

        private byte[] track() {
            return MatroskaWriter.track(AUDIO, 2, "A_VORBIS", element(ElementIds.CODEC_PRIVATE, VorbisSample.codecPrivate()));
        }

        private double toNanos(long samples) {
            return samples * 1e9 / VorbisSample.SAMPLE_RATE;
        }

        /**
         * A cluster for every key frame. Blocks are stored when their last packet starts, so the ones with several packets are up to 200 ms early.
         */
        private byte[] file(int packetsPerBlock) {
            List<byte[]> segment = new ArrayList<>(List.of(element(ElementIds.TRACKS, MatroskaWriter.track(VIDEO, 1, "V_AV1"), this.track())));
            int next = 0;
            for (int time = 0; time < KEY_FRAMES * KEY_FRAME_MILLIS; time += KEY_FRAME_MILLIS) {
                List<byte[]> blocks = new ArrayList<>(List.of(simpleBlock(VIDEO, 0, true, data(200, time))));
                while (next < this.packets.size() && (this.toNanos(this.starts[next]) < (time + KEY_FRAME_MILLIS) * 1e6 || time == (KEY_FRAMES - 1) * KEY_FRAME_MILLIS)) {
                    int end = Math.min(this.packets.size(), next + packetsPerBlock);
                    int blockTime = (int) Math.round(this.toNanos(this.starts[next]) / 1e6) - time;
                    blocks.add((end - next > 1) ? lacedBlock(AUDIO, blockTime, this.packets.subList(next, end)) : simpleBlock(AUDIO, blockTime, true, this.packets.get(next)));
                    next = end;
                }
                segment.add(cluster(time, blocks.toArray(byte[][]::new)));
            }
            return MatroskaWriter.file(segment.toArray(byte[][]::new));
        }

    }

}
