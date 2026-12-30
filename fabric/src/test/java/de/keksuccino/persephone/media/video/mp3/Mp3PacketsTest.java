package de.keksuccino.persephone.media.video.mp3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Mp3PacketsTest {

    /**
     * The headers come from files with known settings, and the sizes are the ones of their frames.
     */
    @ParameterizedTest
    @CsvSource({
            "FFFB9044, 417, 1152, 44100, 2", // 128 kbit/s, joint stereo
            "FFFB9264, 418, 1152, 44100, 2", // The same with padding
            "FFFB14C4, 96, 1152, 48000, 1", // 32 kbit/s
            "FFFAE804, 1440, 1152, 32000, 2", // 320 kbit/s with a checksum
            "FFF314C4, 24, 576, 24000, 1", // 8 kbit/s
            "FFF3E0C4, 522, 576, 22050, 1", // 160 kbit/s
            "FFE318C4, 72, 576, 8000, 1", // 8 kbit/s
            "FFFB0044, 700, 1152, 44100, 2" // Free format
    })
    void firstFourBytesAreEnough(String header, int size, int samples, int sampleRate, int channels) {
        byte[] data = createHeader(header);
        assertEquals(samples, Mp3Packets.getSamples(data, 2, size));
        assertEquals(sampleRate, Mp3Packets.getSampleRate(data, 2, size));
        assertEquals(channels, Mp3Packets.getChannels(data, 2, size));
        assertFalse(Mp3Packets.isOtherLayer(data, 2, size));
        if (header.equals("FFFB0044")) return;
        // Frames that are cut in the middle are broken
        assertEquals(0, Mp3Packets.getSamples(data, 2, size - 1));
        assertEquals(0, Mp3Packets.getSampleRate(data, 2, size - 1));
        assertEquals(0, Mp3Packets.getChannels(data, 2, size - 1));
    }

    @ParameterizedTest
    @CsvSource({"FFFD9044, true", "FFFF9044, true", "FFF59044, true", "FFEB9044, false", "FFFDF044, false", "FFFD9C44, false", "FFF99044, false", "00000000, false"})
    void otherLayersAreNoFrames(String header, boolean otherLayer) {
        byte[] data = createHeader(header);
        assertEquals(0, Mp3Packets.getSamples(data, 2, 5000));
        assertEquals(otherLayer, Mp3Packets.isOtherLayer(data, 2, 5000));
    }

    @Test
    void allFramesOfAPacketCount() {
        byte[] first = Mp3Sample.MPEG1.packets().get(0);
        byte[] second = Mp3Sample.MPEG1.packets().get(1);
        byte[] packet = new byte[20 + first.length + second.length + 9];
        System.arraycopy(first, 0, packet, 20, first.length);
        System.arraycopy(second, 0, packet, 20 + first.length, second.length);
        assertEquals(2 * 1152, Mp3Packets.getSamples(packet, 0, packet.length));
        assertEquals(44100, Mp3Packets.getSampleRate(packet, 0, packet.length));
        // Only the first frame is complete
        assertEquals(1152, Mp3Packets.getSamples(packet, 0, packet.length - 10));
        assertTrue(Mp3Packets.getSamples(Arrays.copyOf(packet, 30), 0, packet.length) <= 1152);
    }

    private static byte[] createHeader(String header) {
        byte[] data = new byte[2 + 4];
        for (int i = 0; i < 4; i++) data[2 + i] = (byte) Integer.parseInt(header.substring(2 * i, (2 * i) + 2), 16);
        return data;
    }

}
