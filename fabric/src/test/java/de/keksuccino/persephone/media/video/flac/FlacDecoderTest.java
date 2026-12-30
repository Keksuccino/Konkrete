package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.ChannelMixer;
import de.keksuccino.persephone.media.video.audio.PcmSamples;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlacDecoderTest {

    /** Position of the MD5 of the original samples in the signature and the stream info. */
    private static final int MD5_POSITION = 26;
    private static final int SAMPLE_RATE = 48000;

    @ParameterizedTest
    @ValueSource(ints = { 16, 24 })
    void samplesOfRealEncodersAreExactlyTheOriginal(int bits) throws GeneralSecurityException {
        byte[] codecPrivate = FlacSample.codecPrivate(bits);
        FrameDecoder decoder = new FrameDecoder(0);
        MessageDigest digest = MessageDigest.getInstance("MD5");
        for (byte[] packet : FlacSample.packets(bits)) {
            decoder.start(packet, 0, packet.length);
            assertTrue(decoder.decodeNext());
            assertEquals(bits, decoder.bits);
            for (int i = 0; i < decoder.header.blockSize; i++) {
                for (int channel = 0; channel < 2; channel++) {
                    for (int shift = 0; shift < bits; shift += 8) digest.update((byte) (decoder.samples[channel][i] >> shift));
                }
            }
        }
        assertArrayEquals(Arrays.copyOfRange(codecPrivate, MD5_POSITION, MD5_POSITION + 16), digest.digest());
    }

    @Test
    void everyFeatureOfTheFormatGivesTheOriginalSamples() {
        for (int bits = 4; bits <= 32; bits++) {
            for (int channels = 1; channels <= FrameHeader.MAX_CHANNELS; channels++) {
                RandomFlacStream stream = new RandomFlacStream((bits * 100L) + channels, SAMPLE_RATE, channels, bits);
                FrameDecoder decoder = new FrameDecoder(bits);
                // Stereo has the most different ways to store it, and 32 bits need special ones
                int frames = (channels != 2) ? 4 : ((bits == 32) ? 200 : 30);
                for (int frame = 0; frame < frames; frame++) {
                    int blockSize = ((frame % 3) == 0) ? (1 + ((frame * 7) % 256)) : (16 * (1 + (frame % 32)));
                    byte[] packet = stream.nextFrame(blockSize);
                    decoder.start(packet, 0, packet.length);
                    String name = bits + " bits, " + channels + " channels, frame " + frame;
                    assertTrue(decoder.decodeNext(), name);
                    assertEquals(blockSize, decoder.header.blockSize, name);
                    for (int channel = 0; channel < channels; channel++) assertArrayEquals(stream.samples[channel], Arrays.copyOf(decoder.samples[channel], blockSize), name);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 8, 16, 24 })
    void stereoOnlyGetsRounded(int bits) throws VideoFormatException {
        RandomFlacStream stream = new RandomFlacStream(1L, SAMPLE_RATE, 2, bits);
        FlacDecoder decoder = new FlacDecoder(stream.codecPrivate(4096), 0, 0.0D);
        assertEquals(2, decoder.getChannels());
        assertEquals(SAMPLE_RATE, decoder.getSampleRate());
        for (int frame = 0; frame < 10; frame++) {
            byte[] packet = stream.nextFrame(500);
            short[] expected = new short[1000];
            for (int i = 0; i < expected.length; i++) expected[i] = PcmSamples.toSample(stream.samples[i & 1][i / 2], bits);
            assertArrayEquals(expected, decode(decoder, packet));
        }
    }

    @Test
    void packetsWithSeveralFramesGiveAllOfTheirSamples() throws VideoFormatException {
        RandomFlacStream stream = new RandomFlacStream(2L, SAMPLE_RATE, 2, 16);
        FlacDecoder decoder = new FlacDecoder(stream.codecPrivate(4096), 0, 0.0D);
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        short[] expected = new short[0];
        for (int frame = 0; frame < 3; frame++) {
            byte[] data = stream.nextFrame(100 + frame);
            packet.writeBytes(data);
            short[] samples = decode(decoder, data);
            int length = expected.length;
            expected = Arrays.copyOf(expected, length + samples.length);
            System.arraycopy(samples, 0, expected, length, samples.length);
        }
        assertArrayEquals(expected, decode(decoder, packet.toByteArray()));
        // The part of a frame at the end isn't usable
        packet.writeBytes(Arrays.copyOf(stream.nextFrame(100), 30));
        assertArrayEquals(expected, decode(decoder, packet.toByteArray()));
        // Never more than what the caller has space for
        ByteArrayOutputStream endless = new ByteArrayOutputStream();
        for (int frame = 0; frame < 10; frame++) endless.writeBytes(stream.nextFrame(4000));
        assertEquals((decoder.getMaxSamplesPerPacket() / 4000) * 8000, decode(decoder, endless.toByteArray()).length);
    }

    @Test
    void brokenPacketsGiveNoSamplesAndDoNotBreakLaterOnes() throws VideoFormatException {
        FlacDecoder decoder = new FlacDecoder(FlacSample.codecPrivate(16), 0, 0.0D);
        byte[] intact = FlacSample.packets(16).get(1);
        short[] expected = decode(decoder, intact);
        assertEquals(1152, expected.length);
        for (int size = 0; size < intact.length; size += 13) assertEquals(0, decode(decoder, Arrays.copyOf(intact, size)).length);
        Random random = new Random(3L);
        for (int i = 0; i < 2000; i++) {
            byte[] damaged = intact.clone();
            for (int changes = random.nextInt(4); changes >= 0; changes--) damaged[random.nextInt(damaged.length)] ^= (byte) (1 + random.nextInt(255));
            assertEquals(0, decode(decoder, damaged).length);
        }
        assertArrayEquals(expected, decode(decoder, intact));
    }

    /**
     * Files can also be broken on purpose, with correct checksums.
     */
    @Test
    void brokenFramesWithCorrectChecksumsDoNoHarm() throws VideoFormatException {
        Random random = new Random(4L);
        for (int bits : new int[] { 8, 16, 32 }) {
            RandomFlacStream stream = new RandomFlacStream(bits, SAMPLE_RATE, 2, bits);
            FlacDecoder decoder = new FlacDecoder(stream.codecPrivate(4096), 0, 0.0D);
            for (int i = 0; i < 200; i++) {
                byte[] packet = stream.nextFrame(16 << random.nextInt(6));
                // Behind the frame header
                for (int changes = random.nextInt(4); changes >= 0; changes--) packet[FrameHeader.MAX_SIZE + random.nextInt(packet.length - FrameHeader.MAX_SIZE - 2)] = (byte) random.nextInt(256);
                int checksum = RandomFlacStream.checksum(Arrays.copyOf(packet, packet.length - 2), 16, 0x8005);
                packet[packet.length - 2] = (byte) (checksum >> 8);
                packet[packet.length - 1] = (byte) checksum;
                assertTrue(decode(decoder, packet).length <= (decoder.getMaxSamplesPerPacket() * 2));
            }
        }
    }

    @Test
    void framesWithAnotherFormatGetConverted() throws VideoFormatException {
        RandomFlacStream stereo = new RandomFlacStream(5L, SAMPLE_RATE, 2, 16);
        FlacDecoder decoder = new FlacDecoder(stereo.codecPrivate(4096), 0, 0.0D);
        byte[] packet = stereo.nextFrame(1000);
        short[] expected = decode(decoder, packet);
        assertEquals(2000, decode(decoder, new RandomFlacStream(6L, SAMPLE_RATE, 1, 16).nextFrame(1000)).length);
        assertEquals(2000, decode(decoder, new RandomFlacStream(7L, SAMPLE_RATE, 6, 16).nextFrame(1000)).length);
        assertEquals(4000, decode(decoder, frameWithRate(24000, 1000)).length);
        // That would be more than what the caller has space for
        assertEquals(0, decode(decoder, frameWithRate(8000, 4000)).length);
        assertEquals(0, decode(decoder, frameWithRate(1, FrameHeader.MAX_BLOCK_SIZE)).length);
        assertArrayEquals(expected, decode(decoder, packet));
        assertEquals(2, decoder.getChannels());
        assertEquals(SAMPLE_RATE, decoder.getSampleRate());
    }

    /**
     * Every new sample rate needs a new filter. Broken files could keep the decoder busy for minutes with tiny frames that always have another one.
     */
    @Test
    void packetsCanChangeTheirFormatOnlyOnce() throws VideoFormatException {
        FlacDecoder decoder = new FlacDecoder(new RandomFlacStream(5L, SAMPLE_RATE, 2, 16).codecPrivate(4096), 0, 0.0D);
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        for (int sampleRate : new int[] { SAMPLE_RATE, 24000, 24000, SAMPLE_RATE, 24000 }) packet.writeBytes(frameWithRate(sampleRate, 100));
        assertEquals((100 + 200 + 200) * 2, decode(decoder, packet.toByteArray()).length);
        // The next packet can have another one again
        assertEquals(200, decode(decoder, frameWithRate(SAMPLE_RATE, 100)).length);
        // Filters for rates that are extremely far apart would be huge
        FlacDecoder low = new FlacDecoder(new RandomFlacStream(5L, 1000, 2, 16).codecPrivate(4096), 0, 0.0D);
        assertEquals(4000 / 32 * 2, decode(low, frameWithRate(32000, 4000)).length);
        assertEquals(0, decode(low, frameWithRate(33000, 4000)).length);
    }

    /**
     * Returns a frame that has the sample rate in its header.
     */
    private static byte[] frameWithRate(int sampleRate, int blockSize) {
        RandomFlacStream stream = new RandomFlacStream(8L, sampleRate, 2, 16);
        FrameHeader header = new FrameHeader();
        while (true) {
            byte[] frame = stream.nextFrame(blockSize);
            assertTrue(header.read(frame, 0, frame.length));
            if (header.sampleRate == sampleRate) return frame;
        }
    }

    @Test
    void channelMaskDecidesAboutTheMix() throws VideoFormatException {
        RandomFlacStream stream = new RandomFlacStream(9L, SAMPLE_RATE, 4, 16);
        byte[] packet = stream.nextFrame(400);
        // Left, right, center and one in the back, but a usual file with 4 channels has two of them in the back and no center
        for (int mask : new int[] { 0, 0x107 }) {
            byte[] codecPrivate = FlacHeadersTest.withComments(stream.codecPrivate(4096), "TITLE=x", "WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0x" + Integer.toHexString(mask));
            short[] expected = new short[800];
            new ChannelMixer(SAMPLE_RATE, Speaker.fromMask(4, mask)).write(stream.samples, 16, 0, 400, expected, 0);
            assertArrayEquals(expected, decode(new FlacDecoder(codecPrivate, 0, 0.0D), packet));
        }
    }

    @Test
    void videoFileTellsTheFormatIfTheHeadersAreMissing() throws VideoFormatException {
        FlacDecoder decoder = new FlacDecoder(new byte[0], 1, FlacSample.SAMPLE_RATE);
        assertEquals(1, decoder.getChannels());
        assertEquals(FlacSample.SAMPLE_RATE, decoder.getSampleRate());
        assertEquals(FrameHeader.MAX_BLOCK_SIZE, decoder.getMaxSamplesPerPacket());
        assertEquals(576, decode(decoder, FlacSample.packets(16).get(0)).length);
        byte[] text = "no headers".getBytes(StandardCharsets.US_ASCII);
        for (double sampleRate : new double[] { 0.0D, -1.0D, 999.0D, 1.0e9D, Double.NaN }) {
            assertEquals(VideoFormatException.Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> new FlacDecoder(text, 2, sampleRate)).getProblem());
        }
        assertThrows(VideoFormatException.class, () -> new FlacDecoder(text, 0, 48000.0D));
        assertThrows(VideoFormatException.class, () -> new FlacDecoder(text, 9, 48000.0D));
    }

    /**
     * Decodes a packet from the middle of an array to the middle of another one.
     */
    private static short[] decode(FlacDecoder decoder, byte[] packet) {
        byte[] data = new byte[packet.length + 7];
        Arrays.fill(data, (byte) 0xFF);
        System.arraycopy(packet, 0, data, 3, packet.length);
        short[] output = new short[(decoder.getMaxSamplesPerPacket() * decoder.getChannels()) + 5];
        int length = decoder.decode(data, 3, packet.length, output, 5) * decoder.getChannels();
        return Arrays.copyOfRange(output, 5, 5 + length);
    }

}
