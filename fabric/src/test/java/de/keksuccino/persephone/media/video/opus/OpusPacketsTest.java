package de.keksuccino.persephone.media.video.opus;

import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpusPacketsTest {

    @Test
    void samplesComeFromTheFirstTwoBytes() {
        int[] silk = { 480, 960, 1920, 2880 };
        int[] hybrid = { 480, 960 };
        int[] celt = { 120, 240, 480, 960 };
        for (int config = 0; config < 32; config++) {
            int samples = (config < 12) ? silk[config % 4] : (config < 16) ? hybrid[config % 2] : celt[config % 4];
            for (int stereo = 0; stereo <= 4; stereo += 4) {
                int toc = (config << 3) | stereo;
                assertEquals(samples, getSamples(toc));
                assertEquals(samples * 2, getSamples(toc | 1));
                assertEquals(samples * 2, getSamples(toc | 2));
                // Up to 120 ms, no matter what the flags in the upper two bits say
                for (int count = 0; count < 64; count++) assertEquals(((samples * count) <= 5760) ? (samples * count) : 0, getSamples(toc | 3, 0xC0 | count));
            }
        }
        assertEquals(0, getSamples());
        assertEquals(0, getSamples(3));
    }

    @Test
    void preSkipComesFromTheHeader() {
        byte[] header = OpusSample.codecPrivate();
        assertEquals(312, OpusPackets.getPreSkip(header));
        header[11] = (byte) 0xFF;
        assertEquals(0xFF38, OpusPackets.getPreSkip(header));
        assertEquals(0, OpusPackets.getPreSkip(Arrays.copyOf(header, 11)));
        assertEquals(0, OpusPackets.getPreSkip(new byte[0]));
        header[0] = 'o';
        assertEquals(0, OpusPackets.getPreSkip(header));
    }

    @Test
    void packetsGetSplitIntoFrames() {
        // One frame, two frames of the same size, and two frames where the first one has its size in front of it
        assertFrames(packet(5, 0x00), 1, 4);
        assertFrames(packet(1, 0x00), 1, 0);
        assertFrames(packet(7, 0x01), 1, 3, 3);
        assertFrames(packet(7, 0x02, 2), 2, 2, 3);
        assertFrames(packet(2, 0x02, 0), 2, 0, 0);
        assertFrames(packet(500, 0x02, 253, 20), 3, 333, 164);
        // Several frames: with the same size, with different sizes, and with padding, whose size can need several bytes
        assertFrames(packet(14, 0x03, 0x03), 2, 4, 4, 4);
        assertFrames(packet(14, 0x03, 0x83, 1, 0), 4, 1, 0, 9);
        assertFrames(packet(14, 0x03, 0x42, 5), 3, 3, 3);
        assertFrames(packet(600, 0x03, 0xC2, 255, 10, 252, 1), 6, 256, 74);
    }

    @Test
    void brokenPacketsAreFound() {
        // The names are the ones of the requirements in RFC 6716, section 3.4
        assertBroken("R1", packet(0));
        assertBroken("R2", packet(1277, 0x00));
        assertBroken("R2", packet(1 + (2 * 1276), 0x01));
        assertBroken("R2", packet(1278, 0x02, 0));
        assertBroken("R2", packet(2 + (2 * 1276), 0x03, 0x02));
        assertBroken("R3", packet(6, 0x01));
        assertBroken("R4", packet(1, 0x02));
        assertBroken("R4", packet(2, 0x02, 252));
        assertBroken("R4", packet(4, 0x02, 3));
        assertBroken("R5", packet(10, 0x03, 0x00));
        assertBroken("R5", packet(9, 0x0B, 0x07));
        assertBroken("R6", packet(1, 0x03));
        assertBroken("R6", packet(9, 0x03, 0x02));
        assertBroken("R6", packet(9, 0x03, 0x42, 7));
        assertBroken("R6", packet(3, 0x03, 0x42, 255));
        assertBroken("R7", packet(3, 0x03, 0x83, 0));
        assertBroken("R7", packet(9, 0x03, 0x83, 3, 3));
        assertBroken("R7", packet(9, 0x03, 0xC3, 3, 1, 3));
    }

    /**
     * The examples are the figures 25 to 29 of RFC 6716. There is more data behind all packets.
     */
    @Test
    void selfDelimitingPacketsTellTheirEnd() {
        assertSelfDelimiting(6, packet(20, 0x00, 4), 2, 4);
        assertSelfDelimiting(2, packet(20, 0x00, 0), 2, 0);
        assertSelfDelimiting(303, packet(400, 0x00, 252, 12), 3, 300);
        assertSelfDelimiting(8, packet(20, 0x01, 3), 2, 3, 3);
        assertSelfDelimiting(10, packet(20, 0x02, 2, 5), 3, 2, 5);
        assertSelfDelimiting(12, packet(20, 0x03, 0x03, 3), 3, 3, 3, 3);
        assertSelfDelimiting(18, packet(20, 0x03, 0x43, 5, 3), 4, 3, 3, 3);
        assertSelfDelimiting(14, packet(20, 0x03, 0x83, 1, 0, 8), 5, 1, 0, 8);
        // The packet can also use all of the data
        assertSelfDelimiting(20, packet(20, 0x03, 0xC2, 6, 1, 8), 5, 1, 8);
        assertSelfDelimiting(20, packet(20, 0x01, 9), 2, 9, 9);
    }

    @Test
    void brokenSelfDelimitingPacketsAreFound() {
        for (byte[] packet : new byte[][] { packet(0), packet(1, 0x00), packet(2, 0x00, 252), packet(5, 0x00, 4), packet(5, 0x01, 2), packet(2, 0x02, 1), packet(6, 0x02, 2, 2), packet(9, 0x03, 0x43, 1, 2), packet(6, 0x03, 0x82, 1, 2), packet(9, 0x03, 0x42, 255, 1) }) {
            assertFalse(new PacketFrames().read(packet, 0, packet.length, true));
        }
    }

    private static void assertSelfDelimiting(int packetSize, byte[] data, int firstOffset, int... sizes) {
        assertEquals(packetSize, readFrames(data, true, firstOffset, sizes).packetEnd);
    }

    private static int getSamples(int... bytes) {
        return OpusPackets.getSamples(packet(bytes.length, bytes), 0, bytes.length);
    }

    private static byte[] packet(int size, int... start) {
        byte[] packet = new byte[size];
        for (int i = 0; i < start.length; i++) packet[i] = (byte) start[i];
        return packet;
    }

    private static void assertFrames(byte[] packet, int firstOffset, int... sizes) {
        assertEquals(packet.length, readFrames(packet, false, firstOffset, sizes).packetEnd);
    }

    /**
     * Reads a packet and checks its frames. All offsets are relative to its start.
     */
    private static PacketFrames readFrames(byte[] packet, boolean selfDelimiting, int firstOffset, int... sizes) {
        PacketFrames frames = new PacketFrames();
        byte[] moved = new byte[packet.length + 5];
        System.arraycopy(packet, 0, moved, 5, packet.length);
        assertTrue(frames.read(moved, 5, packet.length, selfDelimiting));
        assertEquals(sizes.length, frames.count);
        int offset = 5 + firstOffset;
        for (int i = 0; i < sizes.length; i++) {
            assertEquals(sizes[i], frames.sizes[i]);
            assertEquals(offset, frames.offsets[i]);
            offset += sizes[i];
        }
        frames.packetEnd -= 5;
        return frames;
    }

    private static void assertBroken(String requirement, byte[] packet) {
        assertFalse(new PacketFrames().read(packet, 0, packet.length, false), requirement);
    }

}
