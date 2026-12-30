package de.keksuccino.persephone.media.video.ac3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class Ac3PacketsTest {

    /** Rows of table 4.13 of the specification: the code, and the number of 16-bit words for 32, 44.1 and 48 kHz. */
    @ParameterizedTest
    @CsvSource({ "0,96,69,64", "1,96,70,64", "9,192,140,128", "17,384,279,256", "18,480,348,320", "29,1152,836,768", "36,1920,1393,1280", "37,1920,1394,1280" })
    void frameSizesMatchTheSpecification(int sizeCode, int words32, int words44, int words48) {
        int[] words = { words48, words44, words32 };
        int[] sampleRates = { 48000, 44100, 32000 };
        for (int rateCode = 0; rateCode < 3; rateCode++) {
            byte[] frame = createHeader(rateCode, sizeCode, 8, 0b010_00_0_00);
            int size = 2 * words[rateCode];
            assertEquals(sampleRates[rateCode], Ac3Packets.getSampleRate(frame, 0, size));
            assertEquals(1536, Ac3Packets.getSamples(frame, 0, size));
            assertEquals(0, Ac3Packets.getSamples(frame, 0, size - 1));
            assertEquals(0, Ac3Packets.getSampleRate(frame, 0, size - 1));
        }
    }

    /** The byte with acmod, the fields that only some modes have (all bits are set in them), and lfeon. */
    @ParameterizedTest
    @CsvSource({ "00000000,2", "00010000,3", "00100000,1", "00110000,2", "01011000,2", "01011100,3", "01111000,3", "01111100,4", "10011000,3", "10011100,4", "10111110,4", "10111111,5", "11011000,4",
            "11011100,5", "11111110,5", "11111111,6" })
    void channelsIncludeTheOneForLowFrequencies(String modeByte, int channels) {
        byte[] frame = createHeader(0, 20, 8, Integer.parseInt(modeByte, 2));
        assertEquals(channels, Ac3Packets.getChannels(frame, 0, 768));
    }

    @Test
    void onlyVersionsUpTo8AreSupported() {
        for (int version = 0; version < 32; version++) {
            byte[] frame = createHeader(1, 20, version, 0b010_00_0_00);
            boolean supported = version <= 8;
            assertEquals(supported ? 44100 : 0, Ac3Packets.getSampleRate(frame, 0, 834));
            assertEquals(supported ? 2 : 0, Ac3Packets.getChannels(frame, 0, 834));
            assertEquals(supported ? 1536 : 0, Ac3Packets.getSamples(frame, 0, 834));
            assertEquals(supported, Ac3Packets.findOtherFormat(frame, 0, 834) == null);
        }
    }

    @Test
    void allFramesOfAPacketCount() {
        byte[] frame = Arrays.copyOf(createHeader(0, 0, 8, 0b001_0_0000), 128);
        byte[] packet = new byte[5 + (3 * frame.length) + 20];
        for (int i = 0; i < 3; i++) System.arraycopy(frame, 0, packet, 5 + (i * frame.length), frame.length);
        assertEquals(3 * 1536, Ac3Packets.getSamples(packet, 5, packet.length - 5));
        assertEquals(0, Ac3Packets.getSamples(packet, 4, packet.length - 4));
    }

    @Test
    void brokenHeadersGiveNothing() {
        byte[][] headers = { createHeader(3, 20, 8, 0), createHeader(0, 38, 8, 0), new byte[7], Arrays.copyOf(createHeader(0, 0, 8, 0), 6), new byte[0] };
        for (byte[] header : headers) {
            int size = (header.length == 7) ? 4000 : header.length;
            assertEquals(0, Ac3Packets.getSamples(header, 0, size));
            assertEquals(0, Ac3Packets.getSampleRate(header, 0, size));
            assertEquals(0, Ac3Packets.getChannels(header, 0, size));
            assertNull(Ac3Packets.findOtherFormat(header, 0, size));
        }
        // The rest of the header has another meaning in other formats
        assertNotNull(Ac3Packets.findOtherFormat(createHeader(3, 63, 16, 0), 0, 4000));
    }

    private static byte[] createHeader(int rateCode, int sizeCode, int version, int modeByte) {
        return new byte[] { 0x0B, 0x77, 0, 0, (byte) ((rateCode << 6) | sizeCode), (byte) (version << 3), (byte) modeByte };
    }

}
