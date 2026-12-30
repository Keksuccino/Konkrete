package de.keksuccino.persephone.media.video.flac;

import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FlacPacketsTest {

    @Test
    void startOfAPacketTellsItsLength() {
        RandomFlacStream stream = new RandomFlacStream(1L, 44100, 1, 8);
        for (int blockSize : new int[] { 1, 16, 192, 255, 256, 257, 576, 1152, 2304, 4608, 32768, 65535, 4096, 512 }) {
            byte[] packet = stream.nextFrame(blockSize);
            assertEquals(blockSize, FlacPackets.getSamples(packet, 0, Math.min(packet.length, FlacPackets.HEADER_SIZE)));
        }
        byte[] packet = FlacSample.packets(16).get(2);
        assertEquals(48, FlacPackets.getSamples(packet, 0, packet.length));
    }

    @Test
    void brokenHeadersHaveNoLength() {
        byte[] packet = FlacSample.packets(16).get(1);
        FrameHeader header = new FrameHeader();
        header.read(packet, 0, packet.length);
        for (int size = 0; size < header.size; size++) assertEquals(0, FlacPackets.getSamples(packet, 0, size));
        for (int bit = 0; bit < (header.size * 8); bit++) {
            byte[] damaged = packet.clone();
            damaged[bit / 8] ^= (byte) (1 << (bit % 8));
            assertEquals(0, FlacPackets.getSamples(damaged, 0, damaged.length));
        }
    }

    @Test
    void headersTellTheFormat() {
        byte[] codecPrivate = FlacSample.codecPrivate(16);
        assertEquals(FlacSample.SAMPLE_RATE, FlacPackets.getSampleRate(codecPrivate));
        assertEquals(2, FlacPackets.getChannels(codecPrivate));
        assertEquals(576, FlacPackets.getMaxSamples(codecPrivate));
        assertEquals(0, FlacPackets.getSampleRate(Arrays.copyOf(codecPrivate, 20)));
    }

}
