package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import de.keksuccino.persephone.media.video.opus.celt.CeltSample.Packet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CeltDecoderTest {

    /** The last coded band of every bandwidth. */
    private static final int[] END_BANDS = {13, 17, 19, 21};
    private static final int LONG_FRAME = 960;
    /** The final ranges that the reference decoder (libopus) has after the random packets. */
    private static final int RANDOM_RANGES_HASH = -1409833088;

    private final RangeDecoder range = new RangeDecoder();
    private final List<Packet> packets = CeltSample.packets();

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void samplesMatchReferenceDecoder(int channels) {
        CeltDecoder decoder = new CeltDecoder(channels);
        short[] reference = CeltSample.reference(channels);
        float[][] output = new float[channels][LONG_FRAME];
        int next = 0;
        int position = 0;
        for (int i = 0; i < this.packets.size(); i++) {
            int samples = this.decode(decoder, this.packets.get(i).data(), output);
            assertEquals(this.packets.get(i).finalRange(), this.range.getFinalRange(), "Packet " + i);
            for (; next < ((position + samples) * channels); next += CeltSample.REFERENCE_STEP) {
                // Decoders may round differently
                assertEquals(reference[next / CeltSample.REFERENCE_STEP], output[next % channels][(next / channels) - position], 1.0F, "Packet " + i);
            }
            position += samples;
        }
        assertEquals(reference.length, ((next - 1) / CeltSample.REFERENCE_STEP) + 1);
    }

    /**
     * Random packets use all values and modes, and more bits than real ones would have for them.
     */
    @Test
    void randomPacketsMatchReferenceDecoder() {
        CeltDecoder decoder = new CeltDecoder(2);
        float[] reference = CeltSample.randomReference();
        float[][] output = new float[2][LONG_FRAME];
        List<Integer> ranges = new ArrayList<>();
        for (byte[] packet : randomPackets()) {
            int samples = this.decode(decoder, packet, output);
            // They are also much louder than real ones, and the rounding errors belong to the loudest parts
            float peak = 0.0F;
            for (int i = 0; i < samples; i++) peak = Math.max(peak, Math.abs(output[0][i]));
            assertEquals(reference[ranges.size()], output[0][samples / 2], (peak * 1.0e-5F) + 1.0F, "Packet " + ranges.size());
            ranges.add(this.range.getFinalRange());
        }
        assertEquals(RANDOM_RANGES_HASH, ranges.hashCode());
    }

    @Test
    void resetForgetsEverything() {
        CeltDecoder decoder = new CeltDecoder(2);
        float[][] expected = this.decodeAll(decoder);
        for (byte[] packet : randomPackets()) this.decode(decoder, packet, new float[2][LONG_FRAME]);
        decoder.conceal(0, 21, LONG_FRAME, new float[2][LONG_FRAME], 0);
        decoder.reset();
        assertArrayEquals(expected, this.decodeAll(decoder));

        decoder.reset();
        float[][] silence = {{1000.0F, 1000.0F}, {1000.0F, 1000.0F}};
        float[][] output = new float[2][2 * LONG_FRAME];
        for (float[] channel : output) Arrays.fill(channel, silence[0][0]);
        decoder.conceal(0, 21, 2 * LONG_FRAME, output, 0);
        for (float[] channel : output) assertEquals(0.0D, getLevel(channel, 0, channel.length), 1.0e-9D);
    }

    /**
     * The silence flag is one of the first values, so these frames only have the rest of the last one. The Opus decoder needs that for switches to other modes.
     */
    @Test
    void silentFramesOnlyHaveTheOverlap() {
        CeltDecoder decoder = new CeltDecoder(2);
        this.decode(decoder, this.packets.get(0).data(), new float[2][LONG_FRAME]);
        float[][] output = new float[2][LONG_FRAME];
        // The highest numbers of the first value mean silence, and all following bits are 1
        this.decode(decoder, new byte[] { (byte) 0xFC, -1, -1 }, output);
        assertTrue(getLevel(output[0], 0, 60) > 100.0D);
        // The de-emphasis fades out over the time
        assertEquals(0.0D, getLevel(output[0], 360, 600), 1.0e-3D);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void missingFramesFadeOut(int channels) {
        for (int missing = 1; missing < this.packets.size(); missing++) {
            CeltDecoder decoder = new CeltDecoder(channels);
            float[][] output = new float[channels][LONG_FRAME];
            int samples = 0;
            for (Packet packet : this.packets.subList(0, missing)) samples = this.decode(decoder, packet.data(), output);
            double before = getLevel(output[0], 0, samples);
            decoder.conceal(0, 21, 120, output, 0);
            double start = getLevel(output[0], 0, 120);
            assertTrue((start > (0.1D * before)) && (start < (3.0D * before)), "Start of the gap at packet " + missing);
            // Background noise gets quieter slowly, everything else is gone after a second
            for (int i = 0; i < 50; i++) decoder.conceal(0, 21, LONG_FRAME, output, 0);
            assertTrue(getLevel(output[0], 0, LONG_FRAME) < (0.3D * before), "Gap at packet " + missing);
        }
    }

    /**
     * Gaps can have any multiple of 120 samples.
     */
    @Test
    void longGapsAreTheSameAsManyShortOnes() {
        CeltDecoder decoder = new CeltDecoder(2);
        this.decodeAll(decoder);
        float[][] expected = new float[2][7 * LONG_FRAME];
        for (int i = 0; i < 7; i++) decoder.conceal(0, 21, LONG_FRAME, expected, i * LONG_FRAME);
        decoder.reset();
        this.decodeAll(decoder);
        float[][] output = new float[2][7 * LONG_FRAME];
        decoder.conceal(0, 21, 7 * LONG_FRAME, output, 0);
        assertArrayEquals(expected, output);

        float[][] marked = new float[2][LONG_FRAME];
        for (float[] channel : marked) Arrays.fill(channel, Float.NaN);
        decoder.conceal(17, 19, 360, marked, 120);
        for (int i = 0; i < LONG_FRAME; i++) assertEquals((i < 120) || (i >= 480), Float.isNaN(marked[1][i]), "Sample " + i);
    }

    private static List<byte[]> randomPackets() {
        Random random = new Random(1L);
        List<byte[]> packets = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            byte[] packet = new byte[3 + random.nextInt(random.nextBoolean() ? 60 : 600)];
            random.nextBytes(packet);
            packet[0] = (byte) (0x80 | (random.nextInt(32) << 2));
            packets.add(packet);
        }
        return packets;
    }

    /**
     * @return Samples per channel.
     */
    private int decode(CeltDecoder decoder, byte[] packet, float[][] output) {
        this.range.start(packet, 1, packet.length - 1);
        decoder.decode(this.range, getChannels(packet), 0, getEndBand(packet), getSamples(packet), output, 0);
        return getSamples(packet);
    }

    private float[][] decodeAll(CeltDecoder decoder) {
        float[][] all = new float[2][this.packets.size() * LONG_FRAME];
        float[][] output = new float[2][LONG_FRAME];
        int length = 0;
        for (Packet packet : this.packets) {
            int samples = this.decode(decoder, packet.data(), output);
            for (int channel = 0; channel < 2; channel++) System.arraycopy(output[channel], 0, all[channel], length, samples);
            length += samples;
        }
        return all;
    }

    private static int getChannels(byte[] packet) {
        return ((packet[0] & 4) != 0) ? 2 : 1;
    }

    private static int getSamples(byte[] packet) {
        return 120 << ((packet[0] >> 3) & 3);
    }

    private static int getEndBand(byte[] packet) {
        return END_BANDS[(packet[0] >> 5) & 3];
    }

    private static double getLevel(float[] samples, int start, int count) {
        double energy = 0.0D;
        for (int i = start; i < (start + count); i++) energy += samples[i] * samples[i];
        return Math.sqrt(energy / count);
    }

}
