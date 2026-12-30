package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.opus.OpusSample.Packet;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FrameDecoderTest {

    /** The final ranges that the reference decoder (libopus) has after 2000 random packets with all modes. */
    private static final int RANGES_HASH = 1896913899;
    /** The same for 200 random hybrid packets. */
    private static final int HYBRID_RANGES_HASH = 1703411029;
    /** The left sample in the middle of every random hybrid packet, from libopus. */
    private static final String HYBRID_REFERENCE = ""
            + "xFq+KUOAgADBwpJtRQ8DsMXPCABEC14fRRrna8K6ZG7Eqd6sxl5hcsQSwABEp5s2xuPBOEVa4ADBGudJRv9oAMb/GRZFlFgAxRzaskTrAABEsiAARgsUAMKFHDW/CFJgwsFRnsPgTWTDKQAAwVAAAELOAADD7lEPwQAAAENArXjEGCiFROai"
            + "gMEfGR/BZ5nEw3MAAEJ4AABCsAAAwyTUp0EZYE3CbAAAQsoAAEGp1RXCzL2iwywAAMGgAABDDNJSwgQzOsJcAADAoAAAQKPN3kK9ZB0+42sIRTHAScUKYABFGOW0RBnAAETZwABEieAAREzAAMRBQABCBme0Q9VFBkOlNk9CQAAAwigAAEMk"
            + "AWhAiHYZQaAAAEMHAABFOJAAwAc5ZUMplw1AQAAAQpboEkOUntzDgw6LxKHAAMXM5hFFldgARiOLKEPSTQPD1IAARfCUQETQoADDhwAAQ9v3mkb/z8NBIAAARLL7fUNDQUnB5qc+QUa6c8P8gADB49+NxCpAAMQPQABFYBG0RTSQB0X27V1D"
            + "XhTqQ7LX9EYxYADCnAAAQ1AAAD+AAABEdUIdRuIGAEKxrVXB3AXNwsb3qUNZAABAq0lUw9Lam0CgAABGguPyRTnfIEO29ZtBuAAAxCjAAMVhUABFWFAAQkTenEWDTO5CnRYwQd0sdsMBLybCa+0PRwAS0kKdi8DDrlIKxBIqssMLAADFST35"
            + "RLPAAEKmTiBGKmgAxCq/skG3YEdEOoAAQ5mAAESI4ADD/H/5w0VJ3cNuK/ZBIAAARKEAAELQAADD38UGwTd2zEb+wADFto7fRv/kd0H1M/vDnYAARv/9SMQWwABF8hiGRqccAMZqhABBJQmowfpAdEWGOADDQxgFxDNSOsNkAADC8d+exhA8"
            + "SEI0AABFS9tGxUS5fUWT+ADEHwAARCCescT5t3JDa8J/xtz9y0XlcADFneAARv/8iUYFhW9FGDM4Ri0gY0LuAADGDBgAwfj0/kSLm9hDCwAARDyAAMUtUADFKexzRKlFWsHB5/xD0MeaRVy5a0PjEt1EL0AAQkwAAMUFjCE=";

    private final FrameDecoder decoder = new FrameDecoder(2);
    private final float[][] output = new float[2][OpusPackets.MAX_SAMPLES];

    /**
     * Random packets use all values and modes. Most of them are small, so the limits for everything that is only there if there is enough space matter too.
     */
    @Test
    void randomPacketsHaveTheRightFinalRanges() {
        List<Integer> ranges = new ArrayList<>();
        for (byte[] packet : randomPackets(151L, 2000, 0, 32, 60)) {
            this.decode(packet);
            ranges.add(this.decoder.getFinalRange());
        }
        assertEquals(RANGES_HASH, ranges.hashCode());
    }

    @Test
    void randomHybridPacketsMatchReferenceDecoder() {
        ByteBuffer reference = ByteBuffer.wrap(Base64.getDecoder().decode(HYBRID_REFERENCE));
        List<Integer> ranges = new ArrayList<>();
        for (byte[] packet : randomPackets(1L, 200, 12, 4, 200)) {
            int samples = this.decode(packet);
            // They are much louder than real ones, and the rounding errors belong to the loudest parts
            float peak = 0.0F;
            for (int i = 0; i < samples; i++) peak = Math.max(peak, Math.abs(this.output[0][i]));
            assertEquals(reference.getFloat(), this.output[0][samples / 2], (peak * 1.0e-5F) + 1.0F, "Packet " + ranges.size());
            ranges.add(this.decoder.getFinalRange());
        }
        assertEquals(HYBRID_RANGES_HASH, ranges.hashCode());
    }

    /**
     * This hybrid packet says that its redundant frame is larger than the whole packet.
     */
    @Test
    void impossibleRedundantFramesEndTheFrame() {
        this.decode(new byte[] { 0x60, 0x23, 0x15, (byte) 0xDB, 0x4F, 0x26, 0x2E, (byte) 0xA1, 0x02, (byte) 0xD6, 0x6E, (byte) 0xAC });
        assertEquals(0, this.decoder.getFinalRange());
    }

    /**
     * A redundant frame at the start of a SILK frame goes on from the CELT frame before it. If that one is missing, the redundant frame doesn't fit to anything, so it must not replace the start.
     */
    @Test
    void redundantStartNeedsCeltBefore() {
        List<Packet> packets = OpusSample.packets();
        // The first switch from CELT to SILK. The packet behind it is a normal SILK packet with the same bandwidth
        byte[] celt = packets.get(13).data();
        byte[] packet = packets.get(14).data();
        byte[] silk = packets.get(15).data();
        // The redundant frame is at the end of the packet
        byte[] changed = packet.clone();
        changed[changed.length - 5] ^= 0x55;
        assertFalse(Arrays.deepEquals(this.decodeAfter(celt, packet), this.decodeAfter(celt, changed)));
        assertArrayEquals(this.decodeAfter(silk, packet), this.decodeAfter(silk, changed));
    }

    /**
     * Decodes two packets.
     *
     * @return The samples of the second one.
     */
    private float[][] decodeAfter(byte[] before, byte[] packet) {
        this.decoder.reset();
        this.decode(before);
        int samples = this.decode(packet);
        return Arrays.stream(this.output).map(channel -> Arrays.copyOf(channel, samples)).toArray(float[][]::new);
    }

    private static List<byte[]> randomPackets(long seed, int count, int firstConfiguration, int configurations, int maxSize) {
        Random random = new Random(seed);
        List<byte[]> packets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            byte[] packet = new byte[3 + random.nextInt(maxSize)];
            random.nextBytes(packet);
            packet[0] = (byte) (((firstConfiguration + random.nextInt(configurations)) << 3) | (random.nextInt(2) << 2));
            packets.add(packet);
        }
        return packets;
    }

    /**
     * @param packet Has a single frame.
     * @return Samples per channel.
     */
    private int decode(byte[] packet) {
        Configuration configuration = Configuration.of(packet[0]);
        this.decoder.decode(packet, 1, packet.length - 1, configuration, ((packet[0] & 4) != 0) ? 2 : 1, this.output, 0);
        return configuration.samples();
    }

}
