package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.container.AudioFrames;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /** The versions 0 to 8 are AC-3, and 11 to 16 are E-AC-3. */
    @Test
    void versionsThatAreNotInTheSpecificationAreRefused() {
        for (int version = 0; version < 32; version++) {
            byte[] frame = createHeader(1, 20, version, 0b010_00_0_00);
            boolean supported = (version <= 8) || ((version >= 11) && (version <= 16));
            assertEquals(supported ? 44100 : 0, Ac3Packets.getSampleRate(frame, 0, 834));
            assertEquals(supported, Ac3Packets.getSamples(frame, 0, 834) > 0);
            assertEquals(supported, Ac3Packets.getChannels(frame, 0, 834) > 0);
            assertEquals(supported, Ac3Packets.findOtherFormat(frame, 0, 834) == null);
        }
    }

    @ParameterizedTest
    @CsvSource({ "0,256", "1,512", "2,768", "3,1536" })
    void extendedFramesCanBeShorter(int blockCode, int samples) {
        byte[] frame = AudioFrames.eac3(0, 0, blockCode, 2, false);
        assertEquals(samples, Ac3Packets.getSamples(frame, 0, frame.length));
        assertEquals(6 * samples, Ac3Packets.getSamples(join(frame, frame, frame, frame, frame, frame), 0, 6 * frame.length));
        assertEquals(0, Ac3Packets.getSamples(frame, 0, frame.length - 1));
    }

    @ParameterizedTest
    @CsvSource({ "0,2", "1,1", "2,2", "3,3", "4,3", "5,4", "6,4", "7,5" })
    void extendedFramesTellTheirChannels(int mode, int channels) {
        assertEquals(channels, Ac3Packets.getChannels(AudioFrames.eac3(0, 0, 3, mode, false), 0, 200));
        assertEquals(channels + 1, Ac3Packets.getChannels(AudioFrames.eac3(2, 0, 3, mode, true), 0, 200));
    }

    /** Dependent frames have more channels for the main program, and the other programs are something else, like a description of the movie. */
    @Test
    void onlyTheMainProgramCounts() {
        byte[] main = AudioFrames.eac3(0, 0, 0, 7, true);
        byte[] center = AudioFrames.eac3(1, 1, 0, 1, true);
        byte[] other = AudioFrames.eac3(0, 1, 0, 2, false);
        byte[] packet = join(main, center, other, main, center, other);
        assertEquals(512, Ac3Packets.getSamples(packet, 0, packet.length));
        // The channels of the dependent frame only replace the ones that are already there
        assertEquals(6, Ac3Packets.getChannels(packet, 0, packet.length));
        // Blu-ray discs have the main program as AC-3
        byte[] disc = join(AudioFrames.ac3(8, true), AudioFrames.eac3WithMap(6, false, 0b00011010_00000000, false));
        assertEquals(8, Ac3Packets.getChannels(disc, 0, disc.length));
        assertEquals(1536, Ac3Packets.getSamples(disc, 0, disc.length));
        assertEquals(0, Ac3Packets.getChannels(join(center, other), 0, 400));
        assertEquals(0, Ac3Packets.getSamples(join(center, other), 0, 400));
    }

    /** Every bit of the map (table E.1.4), together with the left and the right channel that the main program already has. The number is how many more channels there are. */
    @ParameterizedTest
    @CsvSource({ "5,2", "6,2", "7,1", "8,1", "9,2", "10,2", "11,2", "12,1", "13,2", "14,1", "1,0", "3,0", "15,0" })
    void mapsTellWhereTheChannelsAre(int bit, int more) {
        int map = 0b10100000_00000000 | (0x8000 >> bit);
        for (boolean compr : new boolean[] { false, true }) {
            byte[] packet = join(AudioFrames.ac3(8, true), AudioFrames.eac3WithMap((more == 2) ? 6 : 3, false, map, compr));
            assertEquals(6 + more, Ac3Packets.getChannels(packet, 0, packet.length));
        }
        // The mode for two programs has the fields in front of the map twice
        if (more == 2) {
            byte[] packet = join(AudioFrames.ac3(8, true), AudioFrames.eac3WithMap(0, false, 0x8000 >> bit, true));
            assertEquals(8, Ac3Packets.getChannels(packet, 0, packet.length));
        }
    }

    @Test
    void brokenMapsGetIgnored() {
        byte[] main = AudioFrames.ac3(8, true);
        // A map with more channels than the frame has
        byte[] packet = join(main, AudioFrames.eac3WithMap(6, false, 0xFFFF, false));
        assertEquals(6, Ac3Packets.getChannels(packet, 0, packet.length));
        // Every map fits here, but no program can have that many channels
        packet = join(main, AudioFrames.eac3WithMap(6, false, 0b00000110_00000000, false), AudioFrames.eac3WithMap(6, false, 0b00000000_01100000, false), AudioFrames.eac3WithMap(6, false, 0b00000000_00010100, false));
        assertEquals(Ac3Packets.MAX_PROGRAM_CHANNELS, Ac3Packets.getChannels(packet, 0, packet.length));
    }

    /** Only the start of the packet can be there, and it can end anywhere. */
    @Test
    void arraysCanEndEarlierThanThePacket() {
        byte[] packet = AudioFrames.surround71();
        for (int length = 0; length <= packet.length; length++) {
            byte[] start = Arrays.copyOf(packet, length);
            int channels = Ac3Packets.getChannels(start, 0, packet.length);
            assertTrue((length < Ac3Packets.HEADER_SIZE) ? (channels == 0) : ((channels == 6) || (channels == 8)), "Length " + length);
        }
        assertEquals(8, Ac3Packets.getChannels(packet, 0, packet.length));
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
        byte[][] headers = { createHeader(3, 20, 8, 0), createHeader(0, 38, 8, 0), createHeader(3, 63, 16, 0), new byte[7], Arrays.copyOf(createHeader(0, 0, 8, 0), 6), new byte[0] };
        for (byte[] header : headers) {
            int size = (header.length == 7) ? 4000 : header.length;
            assertEquals(0, Ac3Packets.getSamples(header, 0, size));
            assertEquals(0, Ac3Packets.getSampleRate(header, 0, size));
            assertEquals(0, Ac3Packets.getChannels(header, 0, size));
            assertNull(Ac3Packets.findOtherFormat(header, 0, size));
        }
        // The rest of the header can have another meaning in other versions
        assertNotNull(Ac3Packets.findOtherFormat(createHeader(3, 63, 17, 0), 0, 4000));
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (byte[] part : parts) joined.writeBytes(part);
        return joined.toByteArray();
    }

    private static byte[] createHeader(int rateCode, int sizeCode, int version, int modeByte) {
        // The fourth byte is only the size of E-AC-3 frames. AC-3 has a checksum there
        return new byte[] { 0x0B, 0x77, 0, 100, (byte) ((rateCode << 6) | sizeCode), (byte) (version << 3), (byte) modeByte };
    }

}
