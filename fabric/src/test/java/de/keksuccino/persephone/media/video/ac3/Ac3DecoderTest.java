package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.AudioFrames;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Ac3DecoderTest {

    private static final int FRAME_SAMPLES = 1536;
    /** How many samples depend on the packet before. */
    private static final int OVERLAP = 256;

    private final Ac3Sample stereo = Ac3Sample.STEREO;

    static List<Ac3Sample> samples() {
        return List.of(Ac3Sample.STEREO, Ac3Sample.SURROUND, Ac3Sample.LOW_RATE, Ac3Sample.TWO_PROGRAMS);
    }

    @ParameterizedTest
    @MethodSource("samples")
    void samplesMatchReferenceDecoder(Ac3Sample sample) throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(sample);
        assertEquals(2, decoder.getChannels());
        assertEquals(sample.sampleRate(), decoder.getSampleRate());
        decode(decoder, sample.packets());
        short[] samples = decode(decoder, sample.packets());
        assertEquals(sample.packets().size() * FRAME_SAMPLES * 2, samples.length);
        for (int i = 0; i < sample.reference().length; i++) {
            int position = i * Ac3Sample.REFERENCE_STEP;
            // Decoders may round differently
            assertEquals(sample.reference()[i], samples[position], 1.0D, "Sample " + position);
        }
    }

    @Test
    void decodingFromTheMiddleOnlyChangesTheOverlap() throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(this.stereo);
        decode(decoder, this.stereo.packets());
        short[] all = decode(decoder, this.stereo.packets());
        decoder.reset();
        short[] fresh = decode(decoder, this.stereo.packets());
        assertArrayEquals(Arrays.copyOfRange(all, OVERLAP * 2, all.length), Arrays.copyOfRange(fresh, OVERLAP * 2, fresh.length));
        // Nothing of the old position is left
        assertArrayEquals(decode(createDecoder(this.stereo), this.stereo.packets()), fresh);
    }

    @Test
    void noiseHasTheRightLevelAndIsAlwaysTheSame() throws VideoFormatException {
        byte[] frame = Ac3Sample.NOISE.clone();
        Ac3Decoder decoder = new Ac3Decoder(48000, 2);
        double[] power = new double[2];
        int rounds = 300;
        for (int i = 0; i < rounds; i++) {
            // The checksum decides about the random numbers. It's wrong then, but that doesn't matter as long as there was no correct one
            frame[frame.length - 2] = (byte) (i >> 8);
            frame[frame.length - 1] = (byte) i;
            decoder.reset();
            short[] samples = decode(decoder, List.of(frame, frame));
            short[] again = decode(decoder, List.of(frame));
            assertArrayEquals(again, Arrays.copyOfRange(samples, samples.length / 2, samples.length));
            for (int j = 0; j < again.length; j++) power[j & 1] += ((double) again[j] * again[j]) / (FRAME_SAMPLES * rounds);
        }
        // Another decoder has these levels
        assertEquals(1558.7D, Math.sqrt(power[0]), 0.04D * 1558.7D);
        assertEquals(2174.1D, Math.sqrt(power[1]), 0.04D * 2174.1D);
    }

    @ParameterizedTest
    @MethodSource("samples")
    void brokenPacketsDoNotBreakLaterPackets(Ac3Sample sample) throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(sample);
        short[] output = createOutput(decoder);
        short[] expected = decode(createDecoder(sample), sample.packets());
        Random random = new Random(1L);
        for (int i = 0; i < 500; i++) {
            byte[] packet = damage(sample.packets().get(random.nextInt(sample.packets().size())), random);
            int samples = decoder.decode(packet, 0, packet.length, output, 0);
            assertTrue((samples >= 0) && (samples <= decoder.getMaxSamplesPerPacket()));
            if ((i % 20) == 0) {
                decoder.reset();
                assertArrayEquals(expected, decode(decoder, sample.packets()));
            }
        }
    }

    @Test
    void framesWithWrongChecksumsAreBrokenUnlessAllOfThemAreWrong() throws VideoFormatException {
        byte[] intact = this.stereo.packets().get(0);
        byte[] wrong = intact.clone();
        wrong[wrong.length - 1] ^= 1;
        Ac3Decoder decoder = createDecoder(this.stereo);
        short[] output = createOutput(decoder);
        // Nothing tells yet if the checksums of this file make sense
        assertEquals(FRAME_SAMPLES, decoder.decode(wrong, 0, wrong.length, output, 0));
        for (int i = 0; i < 5; i++) assertEquals(FRAME_SAMPLES, decoder.decode(intact, 0, intact.length, output, 0));
        assertEquals(0, decoder.decode(wrong, 0, wrong.length, output, 0));
        assertEquals(FRAME_SAMPLES, decoder.decode(intact, 0, intact.length, output, 0));
        // The rest of the file comes from a program that calculates them wrong
        int broken = 0;
        while (decoder.decode(wrong, 0, wrong.length, output, 0) == 0) assertTrue(++broken < 10);
        for (int i = 0; i < 20; i++) assertEquals(FRAME_SAMPLES, decoder.decode(wrong, 0, wrong.length, output, 0));
    }

    @Test
    void packetsCanHaveSeveralFrames() throws VideoFormatException {
        byte[] first = this.stereo.packets().get(0);
        byte[] second = this.stereo.packets().get(1);
        short[] single = decode(createDecoder(this.stereo), List.of(first, second, first));
        // The end of the last frame is missing
        byte[] packet = join(first, second, first, Arrays.copyOf(second, second.length - 1));
        assertArrayEquals(single, decode(createDecoder(this.stereo), List.of(packet)));

        // A broken frame in the middle is silent, and the next one is still at its place
        byte[] broken = second.clone();
        Arrays.fill(broken, 20, 60, (byte) 0);
        short[] samples = decode(createDecoder(this.stereo), List.of(join(first, broken, first)));
        assertEquals(single.length, samples.length);
        int frameLength = FRAME_SAMPLES * 2;
        assertArrayEquals(Arrays.copyOf(single, frameLength), Arrays.copyOf(samples, frameLength));
        assertArrayEquals(new short[frameLength], Arrays.copyOfRange(samples, frameLength, 2 * frameLength));
        assertArrayEquals(Arrays.copyOf(single, frameLength), Arrays.copyOfRange(samples, 2 * frameLength, 3 * frameLength));

    }

    /** The frames have 32 kHz, so with 48 kHz, there are 1.5 times as many samples. */
    @ParameterizedTest
    @ValueSource(ints = { 32000, 48000 })
    void longPacketsNeverNeedMoreSpaceThanTheOutputHas(int sampleRate) throws VideoFormatException {
        byte[] packet = Ac3Sample.LOW_RATE.packets().get(0);
        for (int i = 0; i < 4; i++) packet = join(packet, packet);
        int samples = Ac3Packets.getSamples(packet, 0, packet.length);
        assertEquals(8 * FRAME_SAMPLES, samples);
        Ac3Decoder decoder = new Ac3Decoder(sampleRate, 2);
        assertEquals((samples * (sampleRate / 100.0D)) / 320.0D, decoder.decode(packet, 0, packet.length, createOutput(decoder), 0), 1.0D);
    }

    /** More channels and other programs can also come in their own packets. They must not cut off the sound of the main program. */
    @Test
    void packetsWithoutTheMainProgramGetIgnored() throws VideoFormatException {
        byte[] first = this.stereo.packets().get(0);
        byte[] second = this.stereo.packets().get(1);
        short[] expected = decode(createDecoder(this.stereo), List.of(first, second));
        assertArrayEquals(expected, decode(createDecoder(this.stereo), List.of(first, AudioFrames.eac3(1, 0, 3, 2, false), AudioFrames.eac3(0, 1, 3, 2, false), second)));
        // But without anything useful, the sound has a hole there
        short[] interrupted = decode(createDecoder(this.stereo), List.of(first, new byte[20], second));
        assertEquals(expected.length, interrupted.length);
        assertFalse(Arrays.equals(expected, interrupted));
    }

    @Test
    void silenceOfBrokenFramesIsAsLongAsTheFrame() throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(Ac3Sample.SURROUND);
        decode(decoder, Ac3Sample.LOW_RATE.packets());
        // The one before had another sample rate
        byte[] broken = Ac3Sample.SURROUND.packets().get(0).clone();
        Arrays.fill(broken, 20, 60, (byte) 0);
        assertEquals(2 * FRAME_SAMPLES * 2, decode(decoder, List.of(join(broken, Ac3Sample.SURROUND.packets().get(1)))).length);
    }

    @Test
    void theOutputKeepsItsFormat() throws VideoFormatException {
        // The surround frames have 48 kHz
        Ac3Decoder decoder = createDecoder(this.stereo);
        short[] samples = decode(decoder, Ac3Sample.SURROUND.packets());
        assertEquals(2, decoder.getChannels());
        assertEquals((2 * FRAME_SAMPLES * 44100) / 48000, samples.length / 2, 1.0D);
        assertEquals(FRAME_SAMPLES * 2 * 2, decode(decoder, this.stereo.packets()).length);
        assertEquals((FRAME_SAMPLES * 44100) / 32000, decode(decoder, Ac3Sample.LOW_RATE.packets()).length / 2, 1.0D);

        Ac3Decoder mono = new Ac3Decoder(44100, 1);
        assertEquals(1, mono.getChannels());
        assertEquals(FRAME_SAMPLES * 2, decode(mono, this.stereo.packets()).length);
    }

    @Test
    void framesWithOtherChannelsDoNotOverlap() throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(Ac3Sample.TWO_PROGRAMS);
        decode(decoder, Ac3Sample.TWO_PROGRAMS.packets());
        assertArrayEquals(decode(createDecoder(Ac3Sample.SURROUND), Ac3Sample.SURROUND.packets()), decode(decoder, Ac3Sample.SURROUND.packets()));
    }

    @Test
    void onlyTheFirstOfTwoProgramsIsHeard() throws VideoFormatException {
        short[] samples = decode(createDecoder(Ac3Sample.TWO_PROGRAMS), Ac3Sample.TWO_PROGRAMS.packets());
        for (int i = 0; i < samples.length; i += 2) assertEquals(samples[i], samples[i + 1]);
    }

    /**
     * The specification says that decoders have to be silent for them, also if a frame has no other errors.
     */
    @Test
    void versionsThatAreNotInTheSpecificationAreSilent() throws VideoFormatException {
        Ac3Decoder decoder = createDecoder(this.stereo);
        for (int version = 0; version < 32; version++) {
            // These are E-AC-3, which has another header
            if ((version >= 11) && (version <= 16)) continue;
            // The checksum is wrong then, but that doesn't matter as long as there was no correct one
            byte[] frame = this.stereo.packets().get(0).clone();
            frame[5] = (byte) ((version << 3) | (frame[5] & 7));
            assertEquals((version <= 8) ? FRAME_SAMPLES : 0, decoder.decode(frame, 0, frame.length, createOutput(decoder), 0), "Version " + version);
        }
    }

    @Test
    void impossibleFormatsAreRefused() {
        assertEquals(VideoFormatException.Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> new Ac3Decoder(0, 2)).getProblem());
        assertEquals(VideoFormatException.Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> new Ac3Decoder(96000, 2)).getProblem());
        assertEquals(VideoFormatException.Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> new Ac3Decoder(24000, 2)).getProblem());
        assertEquals(VideoFormatException.Problem.AUDIO_CHANNELS, assertThrows(VideoFormatException.class, () -> new Ac3Decoder(48000, 0)).getProblem());
        assertEquals(VideoFormatException.Problem.AUDIO_CHANNELS, assertThrows(VideoFormatException.class, () -> new Ac3Decoder(48000, 17)).getProblem());
    }

    private static Ac3Decoder createDecoder(Ac3Sample sample) throws VideoFormatException {
        return new Ac3Decoder(sample.sampleRate(), sample.channels());
    }

    private static short[] createOutput(Ac3Decoder decoder) {
        return new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
    }

    private static short[] decode(Ac3Decoder decoder, List<byte[]> packets) {
        short[] all = new short[0];
        for (byte[] packet : packets) {
            short[] output = createOutput(decoder);
            int length = decoder.decode(packet, 0, packet.length, output, 0) * decoder.getChannels();
            all = Arrays.copyOf(all, all.length + length);
            System.arraycopy(output, 0, all, all.length - length, length);
        }
        return all;
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (byte[] part : parts) joined.writeBytes(part);
        return joined.toByteArray();
    }

    /**
     * Cuts off a part of the data or changes a few bytes.
     */
    private static byte[] damage(byte[] data, Random random) {
        if (random.nextInt(4) == 0) return Arrays.copyOf(data, random.nextInt(data.length));
        byte[] damaged = data.clone();
        for (int i = random.nextInt(20); i >= 0; i--) damaged[random.nextInt(data.length)] = (byte) random.nextInt(256);
        return damaged;
    }

}
