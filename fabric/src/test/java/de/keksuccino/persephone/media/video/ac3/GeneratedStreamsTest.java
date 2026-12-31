package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decodes random streams of E-AC-3, which use everything that the decoder supports: all channel modes, all lengths of frames, coupling, spectral extension, the hybrid transform, all ways to store exponents,
 * SNR offsets and so on. No normal encoder uses most of these combinations. Number 21 also has dependent frames for 7.1 sound and a second program, and 22 has transients.<br><br>
 *
 * The streams and their references come from an own generator, which calculates everything with the formulas of the specification and not with a decoder. In most streams, nothing is random for the
 * decoder: all bins without a mantissa stay silent. 23 to 25 have noise: in normal and in coupled channels, with the hybrid transform, and with the spectral extension.
 */
class GeneratedStreamsTest {

    /** The references only have every 15th sample of every channel. A wrong value in a spectrum changes all samples of a block, so that's enough. */
    private static final int REFERENCE_STEP = 15;
    /** Half a step of a 16-bit sample. The specification rounds the constants of the hybrid transform to 16 bits, and the decoder has the exact ones. */
    private static final float TOLERANCE = 0.5F;
    private static final int NOISE_ROUNDS = 1000;

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22 })
    void allChannelsMatchTheReference(int stream) {
        byte[] data = read(stream, "eac3");
        FloatBuffer reference = ByteBuffer.wrap(read(stream, "reference")).asFloatBuffer();
        NoiseGenerator noise = new NoiseGenerator();
        FrameReader frame = new FrameReader(noise);
        FrameSynthesis synthesis = new FrameSynthesis(noise);
        float[][] samples = new float[ChannelMode.MAX_CHANNELS + 1][FrameReader.MAX_BLOCKS * BlockSynthesis.BLOCK_SAMPLES];
        int position = 0;
        for (int offset = Ac3Packets.findFrame(data, 0, data.length); offset != Ac3Packets.NOT_FOUND; offset = Ac3Packets.findFrame(data, offset, data.length)) {
            int size = Ac3Packets.getFrameSize(data, offset, data.length - offset);
            assertTrue(frame.read(data, offset, size));
            synthesis.write(frame, samples);
            int count = Ac3Packets.getFrameSamples(data, offset);
            for (int i = 0; i < count; i++, position++) {
                if ((position % REFERENCE_STEP) != 0) continue;
                for (int channel = 0; channel < frame.header.getChannels(); channel++) {
                    assertEquals(reference.get() * 32768.0F, samples[channel][i], TOLERANCE, "Sample " + position + " of channel " + channel);
                }
            }
            offset += size;
        }
        assertEquals(0, reference.remaining());
    }

    /**
     * With many different random numbers, the average of a bin is its exact part, and everything around it is noise. The references have the energy of both for every block and channel.
     */
    @ParameterizedTest
    @ValueSource(ints = { 23, 24, 25 })
    void noiseHasTheRightLevel(int stream) {
        byte[] data = read(stream, "eac3");
        NoiseGenerator noise = new NoiseGenerator();
        FrameReader frame = new FrameReader(noise);
        FrameSynthesis synthesis = new FrameSynthesis(noise);
        float[][] samples = new float[ChannelMode.MAX_CHANNELS + 1][FrameReader.MAX_BLOCKS * BlockSynthesis.BLOCK_SAMPLES];
        double[][][] sums = new double[FrameReader.MAX_BLOCKS][FrameReader.MAX_CHANNELS][CodedChannel.MAX_BINS];
        double[][] energies = new double[FrameReader.MAX_BLOCKS][FrameReader.MAX_CHANNELS];
        for (int round = 0; round < NOISE_ROUNDS; round++) {
            // Neighboring numbers would start with similar noise
            noise.start(round * 0x9E3779B1);
            assertTrue(frame.read(data, 0, data.length));
            synthesis.write(frame, samples);
            for (int block = 0; block < frame.header.blocks; block++) {
                for (int channel = 0; channel < frame.header.getChannels(); channel++) {
                    for (int bin = 0; bin < CodedChannel.MAX_BINS; bin++) {
                        double value = frame.spectrums[channel][block][bin];
                        sums[block][channel][bin] += value;
                        energies[block][channel] += value * value;
                    }
                }
            }
        }
        DoubleBuffer reference = ByteBuffer.wrap(read(stream, "energies")).asDoubleBuffer();
        for (int block = 0; block < frame.header.blocks; block++) {
            for (int channel = 0; channel < frame.header.getChannels(); channel++) {
                double averages = 0.0D;
                for (double sum : sums[block][channel]) averages += (sum / NOISE_ROUNDS) * (sum / NOISE_ROUNDS);
                double all = energies[block][channel] / NOISE_ROUNDS;
                double exactPart = reference.get();
                double noisePart = reference.get();
                String place = "Block " + block + ", channel " + channel;
                assertEquals(noisePart, all - averages, (0.01D * noisePart) + (1.0E-6D * all), place);
                assertEquals(exactPart, averages, (0.01D * exactPart) + (0.01D * noisePart), place);
            }
        }
        assertEquals(0, reference.remaining());
    }

    /** The other tests leave out the {@link Ac3Decoder}. It has to give the same number of samples, and nothing but them. */
    @ParameterizedTest
    @ValueSource(ints = { 0, 3, 7, 15, 21, 22, 25 })
    void decoderPlaysWholePackets(int stream) throws VideoFormatException {
        byte[] data = read(stream, "eac3");
        Ac3Decoder decoder = new Ac3Decoder(Ac3Packets.getSampleRate(data, 0, data.length), Ac3Packets.getChannels(data, 0, data.length));
        short[] output = new short[(decoder.getMaxSamplesPerPacket() + 1) * decoder.getChannels()];
        int samples = decoder.decode(data, 0, data.length, output, 1);
        assertEquals(Ac3Packets.getSamples(data, 0, data.length), samples);
        int highest = 0;
        for (short sample : output) highest = Math.max(highest, Math.abs(sample));
        assertTrue(highest > 500);
        assertEquals(0, output[0]);
        for (int i = 1 + (samples * decoder.getChannels()); i < output.length; i++) assertEquals(0, output[i]);
        // After a reset, nothing of the old position is left
        short[] again = new short[output.length];
        decoder.reset();
        decoder.decode(data, 0, data.length, again, 1);
        assertArrayEquals(output, again);
    }

    private static byte[] read(int stream, String type) {
        String name = String.format("/eac3/%02d.%s", stream, type);
        try (InputStream in = Objects.requireNonNull(GeneratedStreamsTest.class.getResourceAsStream(name), name)) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

}
