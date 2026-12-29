package de.keksuccino.persephone.media.video.vorbis;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VorbisPacketsTest {

    private static final int LONG_BLOCK_SIZE = 2048;

    @Test
    void lengthsAreTheOnesOfTheDecoder() throws VideoFormatException {
        VorbisPackets packets = new VorbisPackets(VorbisSample.codecPrivate());
        VorbisDecoder decoder = new VorbisDecoder(VorbisSample.codecPrivate());
        assertEquals(VorbisSample.SAMPLE_RATE, packets.getSampleRate());

        short[] samples = new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
        int previousBlockSize = 0;
        for (byte[] packet : VorbisSample.packets()) {
            // The first byte is enough
            int blockSize = packets.getBlockSize(packet, 0, 1);
            assertTrue(blockSize > 0);
            int count = decoder.decode(packet, 0, packet.length, samples, 0);
            if (previousBlockSize > 0) assertEquals(count, VorbisPackets.getSamples(previousBlockSize, blockSize));
            // Only long blocks know the size of the one before
            if (previousBlockSize > 0 && blockSize == LONG_BLOCK_SIZE) assertEquals(previousBlockSize, packets.getPreviousBlockSize(packet, 0));
            previousBlockSize = blockSize;
        }
    }

    @Test
    void packetsWithoutSoundHaveNoLength() throws VideoFormatException {
        VorbisPackets packets = new VorbisPackets(VorbisSample.codecPrivate());
        assertEquals(0, packets.getBlockSize(new byte[1], 0, 0));
        // The lowest bit says that it's a header
        assertEquals(0, packets.getBlockSize(new byte[]{3}, 0, 1));
    }

}
