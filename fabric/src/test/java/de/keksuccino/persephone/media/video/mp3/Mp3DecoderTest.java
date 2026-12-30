package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Mp3DecoderTest {

    static Stream<Mp3Sample> samples() {
        return Stream.of(Mp3Sample.MPEG1, Mp3Sample.MPEG2, Mp3Sample.MPEG25);
    }

    @ParameterizedTest
    @MethodSource("samples")
    void samplesMatchReferenceDecoder(Mp3Sample sample) throws VideoFormatException {
        Mp3Decoder decoder = createDecoder(sample);
        assertEquals(sample.channels, decoder.getChannels());
        assertEquals(sample.sampleRate, decoder.getSampleRate());
        short[] samples = decode(decoder, sample.packets());
        assertEquals(10 * sample.channels * ((sample == Mp3Sample.MPEG1) ? 1152 : 576), samples.length);
        short[] reference = sample.reference();
        for (int i = 0; i < reference.length; i++) {
            int position = i * Mp3Sample.REFERENCE_STEP;
            // Decoders may round differently
            assertEquals(reference[i], samples[position], 1.0D, "Sample " + position);
        }
    }

    /**
     * The first frames after a jump need data that isn't there. They have to be silent, but as long as always, and nothing after them may be different.
     */
    @ParameterizedTest
    @MethodSource("samples")
    void framesWithoutTheirDataAreSilent(Mp3Sample sample) throws VideoFormatException {
        List<byte[]> packets = sample.packets();
        Mp3Decoder decoder = createDecoder(sample);
        short[] all = decode(decoder, packets);
        int frame = all.length / packets.size();
        // The main data of a frame starts at most 511 bytes earlier, or 255 with MPEG-2, and the samples need one more frame
        int maxFrames = 4;
        boolean silent = false;
        for (int start = 1; start < (packets.size() - maxFrames); start++) {
            decoder.reset();
            short[] rest = decode(decoder, packets.subList(start, packets.size()));
            assertEquals(all.length - (start * frame), rest.length);
            silent |= Arrays.equals(new short[frame], Arrays.copyOf(rest, frame));
            assertArrayEquals(Arrays.copyOfRange(all, (start + maxFrames) * frame, all.length), Arrays.copyOfRange(rest, maxFrames * frame, rest.length), "Start " + start);
        }
        assertTrue(silent);
    }

    @ParameterizedTest
    @MethodSource("samples")
    void brokenPacketsDoNotBreakLaterPackets(Mp3Sample sample) throws VideoFormatException {
        List<byte[]> packets = sample.packets();
        Mp3Decoder decoder = createDecoder(sample);
        short[] expected = decode(decoder, packets);
        short[] output = createOutput(decoder);
        Random random = new Random(1L);
        for (int i = 0; i < 1500; i++) {
            byte[] packet = damage(packets.get(random.nextInt(packets.size())), random);
            int samples = decoder.decode(packet, 0, packet.length, output, 0);
            assertTrue((samples >= 0) && (samples <= decoder.getMaxSamplesPerPacket()));
            if (Mp3Packets.getSampleRate(packet, 0, packet.length) == sample.sampleRate) assertEquals(Mp3Packets.getSamples(packet, 0, packet.length), samples);
            if ((i % 100) == 0) {
                decoder.reset();
                assertArrayEquals(expected, decode(decoder, packets));
            }
        }
    }

    /**
     * The frame behind a lost one would take its data from the wrong place, which sounds like noise.
     */
    @Test
    void cutFramesDoNotCauseNoise() throws VideoFormatException {
        List<byte[]> packets = Mp3Sample.MPEG1.packets();
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG1);
        short[] output = createOutput(decoder);
        // The first packet has a complete frame and only a part of the next one
        byte[] both = join(packets.get(0), Arrays.copyOf(packets.get(1), 100));
        assertEquals(1152, decoder.decode(both, 0, both.length, output, 0));
        assertEquals(1152, decoder.decode(packets.get(2), 0, packets.get(2).length, output, 0));
        // The sound of the first frame still fades out at the start
        assertArrayEquals(new short[100], Arrays.copyOfRange(output, (2 * 1152) - 100, 2 * 1152));
        // Alone, it gives nothing, and what comes next starts from silence
        assertEquals(0, decoder.decode(packets.get(1), 0, 100, output, 0));
        assertEquals(1152, decoder.decode(packets.get(2), 0, packets.get(2).length, output, 0));
        assertEquals(0, getPeak(output, 2 * 1152));
    }

    @Test
    void packetsCanHaveSeveralFramesAndOtherData() throws VideoFormatException {
        List<byte[]> packets = Mp3Sample.MPEG1.packets();
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG1);
        short[] expected = decode(decoder, packets.subList(0, 5));
        byte[] all = "Something else in front of it".getBytes(StandardCharsets.US_ASCII);
        for (byte[] packet : packets.subList(0, 5)) all = join(all, packet);
        decoder.reset();
        assertArrayEquals(expected, decode(decoder, List.of(join(all, new byte[50]))));
        // The offsets have to count too
        decoder.reset();
        short[] output = new short[expected.length + 200];
        assertEquals(expected.length / 2, decoder.decode(join(new byte[33], all), 33, all.length, output, 200));
        assertArrayEquals(expected, Arrays.copyOfRange(output, 200, output.length));
    }

    @Test
    void moreFramesThanAllowedStayInsideOfTheOutput() throws VideoFormatException {
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG1);
        byte[] packet = Mp3Sample.MPEG1.packets().get(0);
        byte[] all = packet;
        for (int i = 0; i < 20; i++) all = join(all, packet);
        assertEquals(8 * 1152, decoder.decode(all, 0, all.length, createOutput(decoder), 0));
        // Converting the sample rate gives more samples than usual
        decoder = new Mp3Decoder(48000, 2);
        packet = Mp3Sample.MPEG25.packets().get(0);
        all = packet;
        for (int i = 0; i < 7; i++) all = join(all, packet);
        int samples = decoder.decode(all, 0, all.length, createOutput(decoder), 0);
        assertEquals(2 * 6 * 576, samples, 6.0D);
    }

    /**
     * Frames in the free format don't tell their length.
     */
    @Test
    void freeFormatHasTheSameSound() throws VideoFormatException {
        List<byte[]> packets = Mp3Sample.MPEG25.packets();
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG25);
        short[] expected = decode(decoder, packets.subList(0, 1));
        byte[] frame = packets.get(0).clone();
        // Without a bitrate, a padding and a checksum
        frame[1] |= 1;
        frame[2] &= 0x0D;
        frame = join(Arrays.copyOf(frame, 4), Arrays.copyOfRange(frame, 6, frame.length));
        decoder.reset();
        assertArrayEquals(expected, decode(decoder, List.of(frame)));
        decoder.reset();
        short[] three = decode(decoder, List.of(join(join(frame, frame), frame)));
        assertEquals(3 * 576, three.length);
        assertArrayEquals(expected, Arrays.copyOf(three, 576));
    }

    /**
     * Encoders write their name and other information into a frame at the start. With stereo sound of MPEG-1, all of these names are at the same place.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Xing", "Info", "VBRI", "None"})
    void infoFramesAreSilent(String name) throws VideoFormatException {
        byte[] packet = Mp3Sample.MPEG1.packets().get(0).clone();
        System.arraycopy(name.getBytes(StandardCharsets.US_ASCII), 0, packet, 36, 4);
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG1);
        short[] output = createOutput(decoder);
        assertEquals(1152, decoder.decode(packet, 0, packet.length, output, 0));
        assertEquals(!name.equals("None"), getPeak(output, 2 * 1152) == 0);
    }

    /**
     * A wrong checksum means that the frame is broken, except for files whose checksums are all wrong.
     */
    @Test
    void wrongChecksumsOnlyCountInTracksWithRightOnes() throws VideoFormatException {
        List<byte[]> packets = Mp3Sample.MPEG25.packets();
        short[] expected = decode(createDecoder(Mp3Sample.MPEG25), packets);
        List<byte[]> wrong = new ArrayList<>();
        for (byte[] packet : packets) wrong.add(packet.clone());
        for (byte[] packet : wrong) packet[4] ^= 1;
        assertArrayEquals(expected, decode(createDecoder(Mp3Sample.MPEG25), wrong));
        List<byte[]> oneWrong = new ArrayList<>(packets);
        oneWrong.set(4, wrong.get(4));
        assertFalse(Arrays.equals(expected, decode(createDecoder(Mp3Sample.MPEG25), oneWrong)));
        // That happens by accident in long files, and must not make the rest of them silent
        wrong.set(4, packets.get(4));
        assertArrayEquals(expected, decode(createDecoder(Mp3Sample.MPEG25), wrong));
    }

    @Test
    void channelsGetConverted() throws VideoFormatException {
        Mp3Sample sample = Mp3Sample.MPEG25;
        short[] mono = decode(createDecoder(sample), sample.packets());
        short[] stereo = decode(new Mp3Decoder(sample.sampleRate, 2), sample.packets());
        assertEquals(2 * mono.length, stereo.length);
        for (int i = 0; i < mono.length; i++) assertEquals(stereo[2 * i], stereo[(2 * i) + 1]);
        assertTrue(getPeak(stereo, stereo.length) > 1000);
        short[] mixed = decode(new Mp3Decoder(44100, 1), Mp3Sample.MPEG1.packets());
        assertEquals(10 * 1152, mixed.length);
    }

    /**
     * After mono frames, the second channel must not continue with what it had before.
     */
    @Test
    void secondChannelStartsNewAfterMonoFrames() throws VideoFormatException {
        Mp3Decoder decoder = new Mp3Decoder(24000, 2);
        decode(decoder, Mp3Sample.MPEG2.packets());
        decode(decoder, Mp3Sample.MPEG25.packets().subList(0, 1));
        // A valid stereo frame without any sound
        byte[] silence = Arrays.copyOf(Mp3Sample.MPEG2.packets().get(0), 4 + 17);
        silence[1] |= 1;
        silence[2] = (byte) ((silence[2] & 0x0C) | 0x10);
        silence = Arrays.copyOf(silence, 24);
        Arrays.fill(silence, 4, silence.length, (byte) 0);
        short[] samples = decode(decoder, List.of(silence));
        assertEquals(2 * 576, samples.length);
        for (int i = 1; i < samples.length; i += 2) assertEquals(0, samples[i]);
    }

    /**
     * Joined files can have frames with different sample rates. They have to keep their length in seconds.
     */
    @Test
    void sampleRatesGetConverted() throws VideoFormatException {
        Mp3Decoder decoder = new Mp3Decoder(48000, 2);
        short[] samples = decode(decoder, Mp3Sample.MPEG2.packets());
        assertEquals(2 * 2 * 5760, samples.length, 4.0D);
        short[] low = decode(decoder, Mp3Sample.MPEG25.packets());
        assertEquals(2 * 6 * 5760, low.length, 12.0D);
    }

    @ParameterizedTest
    @CsvSource({"44100, 0, AUDIO_CHANNELS", "44100, 3, AUDIO_CHANNELS", "0, 2, BROKEN_DATA", "44000, 2, BROKEN_DATA", "96000, 1, BROKEN_DATA"})
    void impossibleFormatsAreRefused(int sampleRate, int channels, VideoFormatException.Problem problem) {
        assertEquals(problem, assertThrows(VideoFormatException.class, () -> new Mp3Decoder(sampleRate, channels)).getProblem());
    }

    @Test
    void emptyPacketsHaveNoSound() throws VideoFormatException {
        Mp3Decoder decoder = createDecoder(Mp3Sample.MPEG1);
        assertEquals(0, decoder.decode(new byte[0], 0, 0, createOutput(decoder), 0));
        assertEquals(0, decoder.decode(new byte[3000], 0, 3000, createOutput(decoder), 0));
        // In the free format, a frame with a checksum could be shorter than its own side info
        byte[] header = { -1, (byte) 0xFA, 0, 0x44 };
        for (int size = 4; size < (4 + 2 + 32); size++) assertEquals(0, decoder.decode(Arrays.copyOf(header, size), 0, size, createOutput(decoder), 0));
        assertEquals(1152, decoder.decode(Arrays.copyOf(header, 4 + 2 + 32), 0, 4 + 2 + 32, createOutput(decoder), 0));
        assertFalse(Mp3Packets.isOtherLayer(new byte[0], 0, 0));
    }

    private static Mp3Decoder createDecoder(Mp3Sample sample) throws VideoFormatException {
        return new Mp3Decoder(sample.sampleRate, sample.channels);
    }

    private static short[] createOutput(Mp3Decoder decoder) {
        return new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
    }

    private static short[] decode(Mp3Decoder decoder, List<byte[]> packets) {
        short[] output = new short[createOutput(decoder).length * packets.size()];
        int length = 0;
        for (byte[] packet : packets) length += decoder.decode(packet, 0, packet.length, output, length) * decoder.getChannels();
        return Arrays.copyOf(output, length);
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    private static int getPeak(short[] samples, int length) {
        int peak = 0;
        for (int i = 0; i < length; i++) peak = Math.max(peak, Math.abs(samples[i]));
        return peak;
    }

    /**
     * Cuts off a part of the data or changes a few bytes.
     */
    private static byte[] damage(byte[] data, Random random) {
        if (random.nextInt(4) == 0) return Arrays.copyOf(data, random.nextInt(data.length));
        byte[] damaged = data.clone();
        for (int i = random.nextInt(4); i >= 0; i--) damaged[random.nextInt(data.length)] = (byte) random.nextInt(256);
        return damaged;
    }

}
