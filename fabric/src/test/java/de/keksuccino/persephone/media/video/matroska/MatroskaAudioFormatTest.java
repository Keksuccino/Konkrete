package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.AudioFrames;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.DownloadSource;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static de.keksuccino.persephone.media.video.matroska.MatroskaWriter.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Audio whose format isn't only in the header of the track, and PCM, whose blocks can have any length.
 */
@Timeout(20)
class MatroskaAudioFormatTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int RATE = 48000;
    private static final int SAMPLES_PER_MILLI = RATE / 1000;
    /** Of a stereo track with 16 bits. */
    private static final int FRAME_SIZE = 4;
    private static final int HEADER_STRIPPING = 3;
    private static final int ALL_FRAMES = 1;

    @ParameterizedTest
    @CsvSource({"A_PCM/INT/LIT, 8, UNSIGNED, false, 1", "A_PCM/INT/LIT, 16, SIGNED, false, 2", "A_PCM/INT/LIT, 0, SIGNED, false, 2", "A_PCM/INT/LIT, 20, SIGNED, false, 3", "A_PCM/INT/LIT, 24, SIGNED, false, 3", "A_PCM/INT/LIT, 32, SIGNED, false, 4",
            "A_PCM/INT/BIG, 16, SIGNED, true, 2", "A_PCM/INT/BIG, 24, SIGNED, true, 3", "A_PCM/FLOAT/IEEE, 32, FLOAT, false, 4", "A_PCM/FLOAT/IEEE, 64, FLOAT, false, 8", "A_PCM/FLOAT/IEEE, 0, FLOAT, false, 4"})
    void knowsAllFormatsOfPcm(String codecId, int bits, Encoding encoding, boolean bigEndian, int bytes) throws IOException {
        AudioTrackInfo track = open(audioTrack(codecId, 6, bits), simpleBlock(AUDIO, 0, true, new byte[6 * 8])).getAudioTrack();
        assertEquals(List.of(AudioCodec.PCM, 6, (double) RATE), List.of(track.codec(), track.channels(), track.sampleRate()));
        assertEquals(new PcmFormat(encoding, bigEndian, bytes, bytes * 8, RATE, List.of(Speaker.getDefaults(6))), PcmFormat.fromCodecPrivate(track.codecPrivate()));
    }

    @ParameterizedTest
    @CsvSource({"A_PCM/INT/LIT, 2, 40, AUDIO_CODEC", "A_PCM/FLOAT/IEEE, 2, 16, AUDIO_CODEC", "A_PCM/INT/LIT, 33, 16, AUDIO_CHANNELS"})
    void refusesPcmThatNobodyCanRead(String codecId, int channels, int bits, Problem problem) throws IOException {
        assertEquals(problem, open(audioTrack(codecId, channels, bits), simpleBlock(AUDIO, 0, true, new byte[66])).getAudioProblem().getProblem());
    }

    /**
     * Blocks with a whole second of sound are too long for the decoder. All parts have to fit together without a gap, also after a seek into the middle of a block.
     */
    @ParameterizedTest
    @ValueSource(ints = {20, 100, 1000, 2500})
    void longBlocksOfPcmGetSplit(int blockMillis) throws IOException {
        int blocks = 10_000 / blockMillis;
        List<byte[]> clusters = new ArrayList<>(List.of(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), audioTrack("A_PCM/INT/BIG", 2, 16))));
        for (int i = 0; i < blocks; i++) clusters.add(cluster((long) i * blockMillis, simpleBlock(VIDEO, 0, true, data(9, i)), simpleBlock(AUDIO, 0, true, frames(i * blockMillis * SAMPLES_PER_MILLI, blockMillis * SAMPLES_PER_MILLI))));
        MatroskaDemuxer demuxer = new MatroskaDemuxer(new ArrayByteSource(file(clusters.toArray(byte[][]::new))));
        demuxer.selectTracks(demuxer.getAudioTrack().track());

        int all = blocks * blockMillis * SAMPLES_PER_MILLI;
        assertEquals(List.of(0, all), readPcm(demuxer));
        for (int time = 0; time < 10_000; time += 777) {
            demuxer.seek(time * NANOS_PER_MILLI);
            List<Integer> range = readPcm(demuxer);
            assertEquals(all, range.get(1));
            int target = time * SAMPLES_PER_MILLI;
            assertTrue(range.get(0) <= target && range.get(0) >= target - 4000 * SAMPLES_PER_MILLI, "seek to frame " + target + " starts at " + range.get(0));
        }
    }

    /**
     * Every frame contains its own number, so this knows if all packets have the right time and content.
     *
     * @return The first frame and the end of the last one.
     */
    private static List<Integer> readPcm(MatroskaDemuxer demuxer) throws IOException {
        int first = -1;
        int next = 0;
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            ByteBuffer data = ByteBuffer.wrap(packet.data(), packet.offset(), packet.size());
            int frame = data.getInt(packet.offset());
            if (first < 0) first = next = frame;
            assertEquals(Math.round(packet.timestampNanos() * (double) RATE / 1e9), frame);
            assertEquals(Math.round(packet.durationNanos() * (double) RATE / 1e9), packet.size() / FRAME_SIZE);
            assertTrue(packet.size() / FRAME_SIZE <= PcmFormat.MAX_SAMPLES_PER_PACKET);
            while (data.hasRemaining()) assertEquals(next++, data.getInt());
        }
        return List.of(first, next);
    }

    /**
     * What has to get cut off can be more than the last part of a split block.
     */
    @Test
    void discardPaddingGoesThroughAllPartsOfABlock() throws IOException {
        byte[] block = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(AUDIO, 0, 0, frames(0, 9600))), element(ElementIds.DISCARD_PADDING, ByteBuffer.allocate(8).putLong(50 * NANOS_PER_MILLI).array()));
        MatroskaDemuxer demuxer = open(audioTrack("A_PCM/INT/BIG", 2, 16), block);
        List<Long> discarded = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) discarded.add(Math.round(packet.discardPaddingNanos() * (double) RATE / 1e9));
        // 2400 frames, and the last part only has 1408
        assertEquals(List.of(0L, 992L, 1408L), discarded);
    }

    /**
     * Programs copy the format out of other files or write their defaults. Without the first bytes of the frames, which Matroska files can store only once, nobody would find their format.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void codecsWithoutSetupHaveTheFormatOfTheirFirstFrame(boolean stripped) throws IOException {
        checkFormat("A_MPEG/L3", AudioCodec.MP3, AudioFrames.mpeg(AudioFrames.MP3_STEREO, 1), stripped, 2, 44100);
        checkFormat("A_MPEG/L3", AudioCodec.MP3, AudioFrames.mpeg(AudioFrames.MP3_MONO, 1), stripped, 1, 48000);
        checkFormat("A_AC3", AudioCodec.AC3, AudioFrames.ac3(8, true), stripped, 6, 48000);
        checkFormat("A_AC3/BSID9", AudioCodec.AC3, AudioFrames.ac3(8, false), stripped, 2, 48000);
        checkFormat("A_EAC3", AudioCodec.EAC3, AudioFrames.surround71(), stripped, 8, 48000);
        checkFormat("A_EAC3", AudioCodec.EAC3, AudioFrames.ac3(8, true), stripped, 6, 48000);
    }

    private static void checkFormat(String codecId, AudioCodec codec, byte[] frame, boolean stripped, int channels, int sampleRate) throws IOException {
        byte[] stored = stripped ? Arrays.copyOfRange(frame, 2, frame.length) : frame;
        byte[] encoding = stripped ? compression(HEADER_STRIPPING, ALL_FRAMES, Arrays.copyOf(frame, 2)) : new byte[0];
        byte[] audio = element(ElementIds.AUDIO, decimal(ElementIds.SAMPLING_FREQUENCY, 22050), number(ElementIds.CHANNELS, 3));
        // The first block is broken, and the second one contains several frames
        MatroskaDemuxer demuxer = open(track(AUDIO, 2, codecId, audio, encoding), simpleBlock(AUDIO, 0, true, new byte[20]), lacedBlock(AUDIO, 30, List.of(stored, stored)));

        AudioTrackInfo track = demuxer.getAudioTrack();
        assertEquals(List.of(codec, channels, (double) sampleRate), List.of(track.codec(), track.channels(), track.sampleRate()));
        List<Packet> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) packets.add(packet);
        Packet last = packets.get(packets.size() - 1);
        assertArrayEquals(frame, Arrays.copyOfRange(last.data(), last.offset(), last.offset() + last.size()));
        // The length of a frame comes from the real sample rate
        assertEquals(((codec == AudioCodec.MP3) ? 1152 : 1536) * 1e9 / sampleRate, last.durationNanos(), 1.0);
        assertEquals(30 * NANOS_PER_MILLI + last.durationNanos(), last.timestampNanos(), 1.0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A_MPEG/L3", "A_AC3", "A_EAC3"})
    void otherCodecsWithTheSameNameGetRefused(String codecId) throws IOException {
        // Nobody knows how version 9 works
        boolean mpeg = codecId.equals("A_MPEG/L3");
        byte[] frame = mpeg ? AudioFrames.mpeg(AudioFrames.MP2, 1) : AudioFrames.ac3(9, true);
        MatroskaDemuxer demuxer = open(track(AUDIO, 2, codecId), simpleBlock(AUDIO, 0, true, frame));
        assertNull(demuxer.getAudioTrack());
        assertEquals(Problem.AUDIO_CODEC, demuxer.getAudioProblem().getProblem());
        if (mpeg) assertArrayEquals(new Object[]{"MP2"}, demuxer.getAudioProblem().getDetails());
    }

    /**
     * The first packet can be far away from the start, behind a large picture. The video must not start later because of it.
     */
    @Test
    void openingNeverWaitsForTheFirstPacket() throws IOException {
        byte[] audio = element(ElementIds.AUDIO, number(ElementIds.CHANNELS, 3));
        List<byte[]> files = new ArrayList<>();
        // The first file has no audio that can get played, but everything is at the same position
        for (String codecId : List.of("A_MPEG/L2", "A_MPEG/L3")) files.add(file(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, codecId, audio)), cluster(0, simpleBlock(VIDEO, 0, true, data(1000, 1)), simpleBlock(AUDIO, 0, true, AudioFrames.mpeg(AudioFrames.MP3_MONO, 1))), cluster(1000, simpleBlock(VIDEO, 0, true, data(1000, 2)))));
        for (int downloaded = 0; downloaded <= files.get(0).length; downloaded++) {
            MatroskaDemuxer demuxer = openDownload(files.get(1), downloaded);
            assertEquals(openDownload(files.get(0), downloaded) != null, demuxer != null, "after " + downloaded + " bytes");
            if (demuxer != null && downloaded < 1000) assertEquals(3, demuxer.getAudioTrack().channels());
        }
        assertEquals(1, openDownload(files.get(1), files.get(1).length).getAudioTrack().channels());
    }

    /**
     * @return NULL if it would have to wait.
     */
    private static MatroskaDemuxer openDownload(byte[] file, int downloaded) throws IOException {
        DownloadSource source = new DownloadSource(file);
        source.downloaded = downloaded;
        try {
            return new MatroskaDemuxer(source);
        } catch (VideoFormatException ex) {
            throw ex;
        } catch (IOException ex) {
            return null;
        }
    }

    /**
     * What encoders add at the start normally has a time in front of the video. If the audio starts later, it's only recognizable by the delay of the codec.
     */
    @Test
    void theCodecDelayAlsoGetsCutOffIfTheAudioStartsLater() throws IOException {
        byte[] frame = {(byte) 0xF8, 1, 2};
        byte[] track = track(AUDIO, 2, "A_OPUS", number(ElementIds.CODEC_DELAY, 30 * NANOS_PER_MILLI));
        for (int start : new int[]{0, 100}) {
            MatroskaDemuxer demuxer = open(track, simpleBlock(AUDIO, start, true, frame), simpleBlock(AUDIO, start + 20, true, frame), simpleBlock(AUDIO, start + 40, true, frame));
            List<Long> values = new ArrayList<>();
            for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) values.addAll(List.of(packet.timestampNanos() / NANOS_PER_MILLI, packet.discardPaddingNanos() / NANOS_PER_MILLI));
            assertEquals((start == 0) ? List.of(-30L, 0L, -10L, 0L, 10L, 0L) : List.of(70L, -20L, 90L, -10L, 110L, 0L), values);
        }
    }

    private static byte[] frames(int first, int count) {
        ByteBuffer data = ByteBuffer.allocate(count * FRAME_SIZE);
        for (int i = 0; i < count; i++) data.putInt(first + i);
        return data.array();
    }

    /**
     * @param bits 0 leaves them out.
     */
    private static byte[] audioTrack(String codecId, int channels, int bits) {
        return track(AUDIO, 2, codecId, element(ElementIds.AUDIO, decimal(ElementIds.SAMPLING_FREQUENCY, RATE), number(ElementIds.CHANNELS, channels), (bits > 0) ? number(ElementIds.BIT_DEPTH, bits) : new byte[0]));
    }

    private static MatroskaDemuxer open(byte[] audioTrack, byte[]... blocks) throws IOException {
        return new MatroskaDemuxer(new ArrayByteSource(file(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), audioTrack), cluster(0, blocks))));
    }

}
