package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.opus.OpusSample.Packet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpusDecoderTest {

    /** Packets that violate the requirements in RFC 6716, section 3.4. */
    private static final byte[][] BROKEN_PACKETS = { {}, { 3 }, { 1, 5 }, { 2, 4, 0 }, { 3, 0, 7 }, { 11, 9, 0, 0 } };

    private final byte[] codecPrivate = OpusSample.codecPrivate();
    private final List<Packet> packets = OpusSample.packets();

    @Test
    void samplesMatchReferenceDecoder() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        assertEquals(OpusSample.CHANNELS, decoder.getChannels());
        assertEquals(48000, decoder.getSampleRate());
        assertEquals(5760, decoder.getMaxSamplesPerPacket());

        short[] samples = this.decodeAll(decoder);
        assertEquals(OpusSample.SAMPLES * OpusSample.CHANNELS, samples.length);
        short[] reference = OpusSample.reference();
        for (int i = 0; i < reference.length; i++) {
            int sample = i * OpusSample.REFERENCE_STEP;
            // Decoders may round differently
            assertEquals(reference[i], samples[sample], 1.0D, "Sample " + sample);
        }
    }

    @Test
    void finalRangesMatchEncoder() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] output = createOutput(decoder);
        for (int i = 0; i < this.packets.size(); i++) {
            Packet packet = this.packets.get(i);
            assertEquals(OpusPackets.getSamples(packet.data(), 0, packet.data().length), decoder.decode(packet.data(), 0, packet.data().length, output, 0));
            assertEquals(packet.finalRange(), decoder.getFinalRange(), "Packet " + i);
        }
    }

    @Test
    void resetForgetsEverything() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] expected = this.decodeAll(decoder);
        short[] output = createOutput(decoder);
        // The packets have different modes, so different parts of the decoder are in use when the reset comes
        for (int i = 0; i < this.packets.size(); i += 7) {
            for (Packet packet : this.packets.subList(i, Math.min(i + 5, this.packets.size()))) decoder.decode(packet.data(), 0, packet.data().length, output, 0);
            decoder.reset();
            assertArrayEquals(expected, this.decodeAll(decoder));
            decoder.reset();
        }
    }

    /**
     * All decoders share their tables.
     */
    @Test
    void decodersOnDifferentThreadsDoNotDisturbEachOther() throws VideoFormatException {
        short[] expected = this.decodeAll(new OpusDecoder(this.codecPrivate));
        IntStream.range(0, 16).parallel().forEach(i -> {
            try {
                assertArrayEquals(expected, this.decodeAll(new OpusDecoder(this.codecPrivate)));
            } catch (VideoFormatException ex) {
                throw new AssertionError(ex);
            }
        });
    }

    @Test
    void headerDecidesAboutGainAndChannels() throws VideoFormatException {
        short[] normal = this.decodeAll(new OpusDecoder(this.codecPrivate));
        byte[] header = this.codecPrivate.clone();
        // -12 dB
        header[17] = -12;
        short[] quiet = this.decodeAll(new OpusDecoder(header));
        double factor = Math.pow(10.0D, -12.0D / 20.0D);
        for (int i = 0; i < normal.length; i++) assertEquals(normal[i] * factor, quiet[i], 1.0D);

        header = this.codecPrivate.clone();
        header[9] = 1;
        OpusDecoder mono = new OpusDecoder(header);
        assertEquals(1, mono.getChannels());
        short[] samples = this.decodeAll(mono);
        assertEquals(OpusSample.SAMPLES, samples.length);
        // The first packets are mono anyway
        for (int i = 0; i < 1920; i++) assertEquals(normal[i * 2], samples[i], 1.0D);
    }

    @Test
    void brokenPacketsAreIgnored() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] expected = this.decodeAll(decoder);
        decoder.reset();
        short[] output = new short[expected.length + createOutput(decoder).length];
        int length = 0;
        for (int i = 0; i < this.packets.size(); i++) {
            byte[] broken = BROKEN_PACKETS[i % BROKEN_PACKETS.length];
            assertEquals(0, decoder.decode(broken, 0, broken.length, output, length));
            byte[] packet = this.packets.get(i).data();
            length += decoder.decode(packet, 0, packet.length, output, length) * OpusSample.CHANNELS;
        }
        assertArrayEquals(expected, Arrays.copyOf(output, length));
    }

    @Test
    void damagedPacketsDoNotBreakAnything() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] expected = this.decodeAll(decoder);
        short[] output = createOutput(decoder);
        Random random = new Random(1L);
        for (int i = 0; i < 3000; i++) {
            byte[] packet = damage(this.packets.get(random.nextInt(this.packets.size())).data(), random);
            int samples = decoder.decode(packet, 0, packet.length, output, 0);
            assertTrue((samples == 0) || (samples == OpusPackets.getSamples(packet, 0, packet.length)));
        }
        decoder.reset();
        assertArrayEquals(expected, this.decodeAll(decoder));
    }

    @Test
    void emptyFramesFadeOut() throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] output = createOutput(decoder);
        // Packets with a single byte have one empty frame, this one has 20 ms
        byte[] empty = { (byte) 0xFC };
        // There is nothing to go on with at the start
        assertEquals(960, decoder.decode(empty, 0, 1, output, 0));
        assertEquals(0.0D, getLevel(output, 960));
        for (int count = 1; count <= this.packets.size(); count++) {
            decoder.reset();
            int samples = 0;
            for (Packet packet : this.packets.subList(0, count)) samples = decoder.decode(packet.data(), 0, packet.data().length, output, 0);
            double start = getLevel(output, samples);
            for (int i = 0; i < 50; i++) {
                assertEquals(960, decoder.decode(empty, 0, 1, output, 0));
                assertEquals(0, decoder.getFinalRange());
            }
            double end = getLevel(output, 960);
            assertTrue((end * 3.0D) < start, "Packet " + count + ": " + end + " after a second, " + start + " before");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void unexpectedSwitchesAreSmooth(boolean celtFirst) throws VideoFormatException {
        OpusDecoder decoder = new OpusDecoder(this.codecPrivate);
        short[] output = createOutput(decoder);
        double jumps = 0.0D;
        double normalSteps = 0.0D;
        // Jumping to any later packet with another mode gives switches without redundant frames
        for (int first = 5; first < (this.packets.size() - 2); first += 2) {
            for (int second = first + 2; second < this.packets.size(); second++) {
                byte[] before = this.packets.get(first).data();
                byte[] after = this.packets.get(second).data();
                // The highest bit of a packet tells that it's a CELT packet
                if (((before[0] < 0) != celtFirst) || ((after[0] < 0) == celtFirst)) continue;
                decoder.reset();
                for (Packet packet : this.packets.subList(first - 5, first)) decoder.decode(packet.data(), 0, packet.data().length, output, 0);
                int end = decoder.decode(before, 0, before.length, output, 0) * OpusSample.CHANNELS;
                decoder.decode(after, 0, after.length, output, end);
                jumps += getSteps(output, end, end + 1);
                normalSteps += getSteps(output, end - 100, end) / 100.0D;
            }
        }
        assertTrue(jumps < (normalSteps * 1.5D), jumps + " at the switches, normal is " + normalSteps);
    }

    /**
     * Adds up the differences between the samples and the ones before them.
     */
    private static double getSteps(short[] samples, int start, int end) {
        double steps = 0.0D;
        for (int i = start; i < end; i++) steps += Math.abs(samples[i] - samples[i - OpusSample.CHANNELS]);
        return steps;
    }

    private static double getLevel(short[] samples, int count) {
        double energy = 0.0D;
        for (int i = 0; i < (count * OpusSample.CHANNELS); i++) energy += samples[i] * samples[i];
        return Math.sqrt(energy / count);
    }

    private static short[] createOutput(OpusDecoder decoder) {
        return new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
    }

    private short[] decodeAll(OpusDecoder decoder) {
        short[] output = new short[(OpusSample.SAMPLES + decoder.getMaxSamplesPerPacket()) * decoder.getChannels()];
        int length = 0;
        for (Packet packet : this.packets) length += decoder.decode(packet.data(), 0, packet.data().length, output, length) * decoder.getChannels();
        return Arrays.copyOf(output, length);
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
