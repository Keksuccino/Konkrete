package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.AudioFrames;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.mp4.Mp4Writer.Layout;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The codecs of audio tracks, and PCM, which has another idea of samples than all others.
 */
@Timeout(20)
class Mp4AudioTest {

    private static final int RATE = 48000;
    /** Of a stereo track with 16 bits. */
    private static final int FRAME_SIZE = 4;
    private static final int MAX_FRAMES = PcmFormat.MAX_SAMPLES_PER_PACKET;
    /** Decoding can only start at the start of a sample. */
    private static final int MAX_SAMPLE_FRAMES = 9000;

    /**
     * @param bits What the sample entry says. Newer types always have 16 there.
     */
    @ParameterizedTest
    @CsvSource({"'raw ', 8, UNSIGNED, true, 1", "NONE, 8, UNSIGNED, true, 1", "NONE, 16, SIGNED, true, 2", "twos, 8, SIGNED, true, 1", "twos, 16, SIGNED, true, 2", "twos, 24, SIGNED, true, 3", "sowt, 16, SIGNED, false, 2", "in24, 16, SIGNED, true, 3", "in32, 16, SIGNED, true, 4", "fl32, 16, FLOAT, true, 4", "fl64, 16, FLOAT, true, 8"})
    void knowsAllTypesOfPcm(String type, int bits, Encoding encoding, boolean bigEndian, int bytes) throws IOException {
        byte[] entry = audioEntry(type, 2, RATE);
        entry[27] = (byte) bits;
        PcmFormat expected = new PcmFormat(encoding, bigEndian, bytes, bytes * 8, RATE, List.of(Speaker.getDefaults(2)));
        assertEquals(expected, readFormat(entry));

        // QuickTime version 1 has more fields, and a box that can turn the order of the bytes around
        entry = audioEntry(type, 2, RATE, ints(1, bytes, 2 * bytes, 2), box("wave", box("frma", text(type)), box("enda", shorts(1)), ints(8, 0)));
        entry[17] = 1;
        entry[27] = (byte) bits;
        assertEquals(new PcmFormat(encoding, false, bytes, bytes * 8, RATE, expected.speakers()), readFormat(entry));
    }

    @ParameterizedTest
    @CsvSource({"ipcm, 1, 24, SIGNED, false, 3", "ipcm, 0, 20, SIGNED, true, 3", "ipcm, 1, 16, SIGNED, false, 2", "fpcm, 0, 64, FLOAT, true, 8", "fpcm, 1, 32, FLOAT, false, 4"})
    void readsTheFormatOfIsoPcm(String type, int flags, int bits, Encoding encoding, boolean bigEndian, int bytes) throws IOException {
        byte[] speakers = fullBox("chnl", 0, 0, new byte[]{1, 0, 2, 0, 1});
        byte[] entry = audioEntry(type, 3, RATE, fullBox("pcmC", 0, 0, new byte[]{(byte) flags, (byte) bits}), speakers);
        assertEquals(new PcmFormat(encoding, bigEndian, bytes, bytes * 8, RATE, List.of(Speaker.FRONT_CENTER, Speaker.FRONT_LEFT, Speaker.FRONT_RIGHT)), readFormat(entry));
    }

    /**
     * @param flags Float 1, highest byte first 2, signed 4, packed 8, unused bits at the bottom 16.
     */
    @ParameterizedTest
    @CsvSource({"9, 32, 4, FLOAT, false, 32", "14, 24, 3, SIGNED, true, 24", "22, 20, 3, SIGNED, true, 24", "6, 20, 3, SIGNED, true, 20", "8, 8, 1, UNSIGNED, false, 8"})
    void readsVersion2OfQuickTime(int flags, int bits, int bytes, Encoding encoding, boolean bigEndian, int usedBits) throws IOException {
        byte[] entry = audioEntry("lpcm", 3, 1, ints(72), longs(Double.doubleToLongBits(96000.0)), ints(6, 0x7F000000, bits, flags, bytes * 6, 1), fullBox("chan", 0, 0, ints(1 << 16, 0x3F, 0)));
        entry[17] = 2;
        assertEquals(new PcmFormat(encoding, bigEndian, bytes, usedBits, 96000, List.of(Speaker.getDefaults(6))), readFormat(entry));
    }

    /**
     * The normal field for the sample rate only has 16 bits, so higher ones are 0 there. Without another box, the time scale of the track is the sample rate.
     */
    @Test
    void highSampleRatesAreSomewhereElse() throws IOException {
        byte[] format = fullBox("pcmC", 0, 0, new byte[]{1, 16});
        assertEquals(192000, readFormat(192000, audioEntry("ipcm", 2, 0, format)).sampleRate());
        assertEquals(96000, readFormat(192000, audioEntry("ipcm", 2, 0, fullBox("srat", 0, 0, ints(96000)), format)).sampleRate());
    }

    @ParameterizedTest
    @CsvSource({"ipcm, 2, AUDIO_CODEC", "in24, 0, AUDIO_CODEC", "in24, 33, AUDIO_CHANNELS"})
    void refusesPcmThatNobodyCanRead(String type, int channels, Problem problem) throws IOException {
        assertEquals(problem, open(audioTrack(RATE, audioEntry(type, channels, RATE)).add(new byte[6], 1)).getAudioProblem().getProblem());
    }

    private static PcmFormat readFormat(byte[] entry) throws IOException {
        return readFormat(RATE, entry);
    }

    private static PcmFormat readFormat(int timeScale, byte[] entry) throws IOException {
        AudioTrackInfo track = open(audioTrack(timeScale, entry)).getAudioTrack();
        assertEquals(AudioCodec.PCM, track.codec());
        PcmFormat format = PcmFormat.fromCodecPrivate(track.codecPrivate());
        assertEquals(List.of(format.speakers().size(), (double) format.sampleRate()), List.of(track.channels(), track.sampleRate()));
        return format;
    }

    /**
     * MP4 files have one sample for every moment of the sound. Reading them one by one would be much too slow.
     *
     * @param sizeBits See {@link Mp4Track#sizeBits(int)}. A list of sizes makes no difference, because all of them are the same anyway.
     */
    @ParameterizedTest
    @CsvSource({"HEADER_FIRST, 0", "HEADER_FIRST, 32", "HEADER_LAST, 0", "FRAGMENTS, 32", "HEADER_AND_FRAGMENTS, 0"})
    void smallSamplesGetCombined(Layout layout, int sizeBits) throws IOException {
        Mp4Track audio = pcmTrack().samplesPerChunk(6000).sizeBits(sizeBits);
        for (int i = 0; i < 16000; i++) audio.add(frames(i, 1), 1);
        checkPcm(new ArrayByteSource(file(layout, videoTrack(), audio)), List.of(MAX_FRAMES, 6000 - MAX_FRAMES, MAX_FRAMES, 6000 - MAX_FRAMES, 4000));
    }

    /**
     * Movie fragments normally don't need any list for them.
     */
    @Test
    void smallSamplesOfMovieFragmentsGetCombined() throws IOException {
        byte[] start = fragmentedStart(videoTrack(), pcmTrack());
        byte[] runs = fullBox("tfhd", 0, 0x020018, ints(AUDIO, 1, FRAME_SIZE));
        byte[] first = fragmentWith(0, runs, frames(0, 10000));
        byte[] second = fragmentWith(10000, runs, frames(10000, 3000));
        checkPcm(new ArrayByteSource(join(start, first, second)), List.of(MAX_FRAMES, MAX_FRAMES, 10000 - 2 * MAX_FRAMES, 3000));
    }

    private static byte[] fragmentWith(int time, byte[] header, byte[] frames) {
        byte[] boxes = NOTHING;
        for (int round = 0; round < 2; round++) {
            boxes = box("moof", box("traf", header, fullBox("tfdt", 0, 0, ints(time)), fullBox("trun", 0, 1, ints(frames.length / FRAME_SIZE, boxes.length + 8))));
        }
        return join(boxes, box("mdat", frames));
    }

    /**
     * Others put a whole second or more into one sample, which is too long for the decoder.
     */
    @ParameterizedTest
    @EnumSource(value = Layout.class, names = {"HEADER_FIRST", "FRAGMENTS"})
    void largeSamplesGetSplit(Layout layout) throws IOException {
        Mp4Track audio = pcmTrack().add(frames(0, MAX_SAMPLE_FRAMES), MAX_SAMPLE_FRAMES).add(frames(MAX_SAMPLE_FRAMES, 1000), 1000).add(frames(10000, 5000), 5000);
        checkPcm(new ArrayByteSource(file(layout, videoTrack(), audio)), List.of(MAX_FRAMES, MAX_FRAMES, MAX_SAMPLE_FRAMES - 2 * MAX_FRAMES, 1000, MAX_FRAMES, 5000 - MAX_FRAMES));
    }

    /**
     * Old QuickTime files say that every sample has a single byte.
     */
    @Test
    void theFormatKnowsTheSizeBetterThanTheTable() throws IOException {
        Mp4Track audio = pcmTrack().samplesPerChunk(5000).sizeBits(0);
        for (int i = 0; i < 5000; i++) audio.add(frames(i, 1), 1);
        byte[] file = file(Layout.HEADER_FIRST, videoTrack(), audio);
        int sizes = new String(file, StandardCharsets.ISO_8859_1).lastIndexOf("stsz") + 8;
        assertEquals(FRAME_SIZE, ByteBuffer.wrap(file).getInt(sizes));
        ByteBuffer.wrap(file).putInt(sizes, 1);
        checkPcm(new ArrayByteSource(file), List.of(MAX_FRAMES, 5000 - MAX_FRAMES));
    }

    @Test
    void cutOffFilesOnlyLoseWhatIsMissing() throws IOException {
        Mp4Track audio = pcmTrack().samplesPerChunk(5000).sizeBits(0);
        for (int i = 0; i < 5000; i++) audio.add(frames(i, 1), 1);
        byte[] file = file(Layout.HEADER_FIRST, audio, videoTrack());
        int end = file.length - videoTrackData().length - 100 * FRAME_SIZE - 2;
        checkPcm(new ArrayByteSource(Arrays.copyOf(file, end)), List.of(MAX_FRAMES, 5000 - MAX_FRAMES - 101));
    }

    /**
     * Samples that can't be in the file must not get split. A few of them would have millions of parts, and the search for a time would look at every single one.
     */
    @Test
    void hugeSamplesOfMovieFragmentsGetLeftOutAtOnce() throws IOException {
        byte[] header = fullBox("tfhd", 0, 0x020000, ints(AUDIO));
        // All with their own size. They take no time, so a search has to go through all of them
        byte[] samples = ints(0, 0xFFFFFFFF, 0, 0xFFFFFFF0);
        byte[] runs = fullBox("trun", 0, 0x300, ints(2000), join(Collections.nCopies(1000, samples).toArray(byte[][]::new)));
        byte[] broken = box("moof", box("traf", header, fullBox("tfdt", 0, 0, ints(0)), runs));
        Mp4Demuxer demuxer = new Mp4Demuxer(new ArrayByteSource(join(fragmentedStart(videoTrack(), pcmTrack()), broken, fragmentWith(5000, fullBox("tfhd", 0, 0x020018, ints(AUDIO, 1, FRAME_SIZE)), frames(5000, 1000)))));
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            demuxer.seek(5500 * 1_000_000_000L / RATE);
            assertEquals(5000, ByteBuffer.wrap(demuxer.readPacket().data()).getInt());
        });
    }

    /**
     * Every frame contains its own number, so this knows for every packet if it has the right time and content.
     *
     * @param frames Of every packet.
     */
    private static void checkPcm(ArrayByteSource file, List<Integer> frames) throws IOException {
        Mp4Demuxer demuxer = new Mp4Demuxer(file);
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        assertEquals(frames, readPcm(demuxer, 0));
        int all = frames.stream().mapToInt(Integer::intValue).sum();
        for (int target = 0; target < all; target += 777) {
            demuxer.seek(target * 1_000_000_000L / RATE);
            readPcm(demuxer, target);
        }
    }

    /**
     * @param target The first packet has to start at this frame or not much earlier.
     * @return How many frames every packet has.
     */
    private static List<Integer> readPcm(Mp4Demuxer demuxer, int target) throws IOException {
        List<Integer> sizes = new ArrayList<>();
        int next = -1;
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            ByteBuffer data = ByteBuffer.wrap(packet.data(), packet.offset(), packet.size());
            int frame = data.getInt(packet.offset());
            if (next < 0) {
                assertTrue(frame <= target && frame > target - MAX_SAMPLE_FRAMES, "seek to frame " + target + " starts at " + frame);
            } else {
                assertEquals(next, frame);
            }
            next = frame;
            while (data.hasRemaining()) assertEquals(next++, data.getInt());
            assertEquals(frame, Math.round(packet.timestampNanos() * (double) RATE / 1e9));
            assertEquals(next - frame, Math.round(packet.durationNanos() * (double) RATE / 1e9));
            sizes.add(next - frame);
        }
        return sizes;
    }

    private static byte[] frames(int first, int count) {
        ByteBuffer data = ByteBuffer.allocate(count * FRAME_SIZE);
        for (int i = 0; i < count; i++) data.putInt(first + i);
        return data.array();
    }

    private static Mp4Track pcmTrack() {
        return new Mp4Track(AUDIO, "soun", RATE, audioEntry("twos", 2, RATE));
    }

    /**
     * MP3 has no setup data, and the sample entry often just says stereo. The first sample knows it better.
     */
    @ParameterizedTest
    @CsvSource({"mp4a, 107", "mp4a, 105", "'.mp3', 0"})
    void mp3TracksHaveTheFormatOfTheirFirstPacket(String type, int objectType) throws IOException {
        byte[] entry = audioEntry(type, 2, 32000, (objectType == 0) ? NOTHING : elementaryStream(objectType, NOTHING));
        for (Layout layout : new Layout[]{Layout.HEADER_FIRST, Layout.FRAGMENTS}) {
            // Something broken comes first
            AudioTrackInfo track = open(layout, audioTrack(RATE, entry).add(data(100, 1), 1152).add(AudioFrames.mpeg(AudioFrames.MP3_MONO, 1), 1152)).getAudioTrack();
            assertEquals(List.of(AudioCodec.MP3, 1, 48000.0, 0), List.of(track.codec(), track.channels(), track.sampleRate(), track.codecPrivate().length));
        }
    }

    /**
     * All layers of MPEG audio have the same number in the file.
     */
    @Test
    void otherLayersAreAnotherCodec() throws IOException {
        VideoFormatException problem = open(audioTrack(RATE, audioEntry("mp4a", 2, RATE, elementaryStream(0x6B, NOTHING))).add(AudioFrames.mpeg(AudioFrames.MP2, 1), 1152)).getAudioProblem();
        assertEquals(Problem.AUDIO_CODEC, problem.getProblem());
        assertArrayEquals(new Object[]{"MP2"}, problem.getDetails());
    }

    @Test
    void ac3TracksHaveTheFormatOfTheirBoxOrTheirFirstPacket() throws IOException {
        // 44100 Hz, version 8, 5 channels and the subwoofer
        byte[] entry = audioEntry("ac-3", 2, RATE, box("dac3", HexFormat.of().parseHex("503c00")));
        AudioTrackInfo track = open(audioTrack(RATE, entry)).getAudioTrack();
        assertEquals(List.of(AudioCodec.AC3, 6, 44100.0), List.of(track.codec(), track.channels(), track.sampleRate()));
        track = open(audioTrack(RATE, entry).add(AudioFrames.ac3(8, false), 1536)).getAudioTrack();
        assertEquals(List.of(2, 48000.0), List.of(track.channels(), track.sampleRate()));
        // QuickTime files and others can leave out the box
        assertEquals(6, open(audioTrack(RATE, audioEntry("ac-3", 2, RATE)).add(AudioFrames.ac3(8, true), 1536)).getAudioTrack().channels());
        // Nobody knows how version 9 works
        assertEquals(Problem.AUDIO_CODEC, open(audioTrack(RATE, entry).add(AudioFrames.ac3(9, true), 1536)).getAudioProblem().getProblem());
    }

    @Test
    void eac3TracksKnowAllChannels() throws IOException {
        // 640 kbit/s, one program with 48000 Hz, version 16, 5 channels and the subwoofer. The second one also has a dependent frame with two more channels in the back
        for (List<Object> box : List.<List<Object>>of(List.of("1400200f00", 6), List.of("1400200f0202", 8), List.of("1400200f0204", 7), List.of("1400200f03ff", 16), List.of("1400200f01ff", 6))) {
            byte[] entry = audioEntry("ec-3", 2, RATE, box("dec3", HexFormat.of().parseHex((String) box.get(0))));
            AudioTrackInfo track = open(audioTrack(RATE, entry)).getAudioTrack();
            assertEquals(List.of(AudioCodec.EAC3, box.get(1), 48000.0), List.of(track.codec(), track.channels(), track.sampleRate()));
            assertEquals(2, open(audioTrack(RATE, entry).add(AudioFrames.eac3(0, 0, 3, 2, false), 1536)).getAudioTrack().channels());
        }
        // Without the box, the first packet is enough
        assertEquals(8, open(audioTrack(RATE, audioEntry("ec-3", 2, RATE)).add(AudioFrames.surround71(), 1536)).getAudioTrack().channels());
        assertEquals(AudioCodec.EAC3, open(audioTrack(RATE, audioEntry("mp4a", 2, RATE, elementaryStream(0xA6, NOTHING))).add(AudioFrames.surround71(), 1536)).getAudioTrack().codec());
        // Broken boxes get ignored
        assertEquals(2, open(audioTrack(RATE, audioEntry("ec-3", 2, RATE, box("dec3", HexFormat.of().parseHex("1400200f"))))).getAudioTrack().channels());
        assertEquals(2, open(audioTrack(RATE, audioEntry("ec-3", 2, RATE, box("dec3", HexFormat.of().parseHex("1400e00f00"))))).getAudioTrack().channels());
    }

    /**
     * The same decoder plays both, so files can switch between them.
     */
    @Test
    void ac3TracksCanContinueWithEac3() throws IOException {
        byte[] first = AudioFrames.ac3(8, true);
        byte[] second = AudioFrames.surround71();
        Mp4Track audio = new Mp4Track(AUDIO, "soun", 48000, audioEntry("ac-3", 2, 48000), audioEntry("ec-3", 2, 48000), audioEntry("twos", 2, 48000)).samplesPerChunk(1).chunkEntries(chunk -> chunk + 1);
        Mp4Demuxer demuxer = open(audio.add(first, 1536).add(second, 1536).add(first, 1536));
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        assertEquals(first.length, demuxer.readPacket().size());
        assertEquals(second.length, demuxer.readPacket().size());
        assertNull(demuxer.readPacket());
    }

    @Test
    void flacTracksGetTheStartOfAFlacFile() throws IOException {
        // 96000 Hz, 6 channels and 24 bits. The sample entry can't have such a high sample rate
        byte[] blocks = join(HexFormat.of().parseHex("80000022" + "10001000" + "000000000000"), ints(96000 << 12 | 5 << 9 | 23 << 4), new byte[20]);
        AudioTrackInfo track = open(audioTrack(96000, audioEntry("fLaC", 2, 0, fullBox("dfLa", 0, 0, blocks)))).getAudioTrack();
        assertArrayEquals(join(text("fLaC"), blocks), track.codecPrivate());
        assertEquals(List.of(AudioCodec.FLAC, 6, 96000.0), List.of(track.codec(), track.channels(), track.sampleRate()));
    }

    /**
     * Tracks can change their sample entry. The samples of one that the decoder can't go on with get left out.
     */
    @Test
    void onlySamplesThatFitToTheDecoderGetPlayed() throws IOException {
        byte[] other = audioEntry("sowt", 2, RATE);
        byte[] same = audioEntry("twos", 2, RATE, box("free", new byte[3]));
        Mp4Track audio = new Mp4Track(AUDIO, "soun", RATE, audioEntry("twos", 2, RATE), other, same).samplesPerChunk(100).chunkEntries(chunk -> chunk + 1);
        for (int i = 0; i < 300; i++) audio.add(frames(i, 1), 1);
        Mp4Demuxer demuxer = open(audio);
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        assertEquals(0, demuxer.readPacket().timestampNanos());
        assertEquals(200, Math.round(demuxer.readPacket().timestampNanos() * (double) RATE / 1e9));
        assertNull(demuxer.readPacket());
    }

    private static Mp4Track audioTrack(int timeScale, byte[] entry) {
        return new Mp4Track(AUDIO, "soun", timeScale, entry);
    }

    private static byte[] videoTrackData() {
        return data(20, 1);
    }

    private static Mp4Track videoTrack() {
        return new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry("av01")).add(videoTrackData(), 20);
    }

    private static Mp4Demuxer open(Mp4Track audio) throws IOException {
        return open(Layout.HEADER_FIRST, audio);
    }

    private static Mp4Demuxer open(Layout layout, Mp4Track audio) throws IOException {
        return new Mp4Demuxer(new ArrayByteSource(file(layout, videoTrack(), audio)));
    }

}
