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

    /** The final ranges that the reference decoder (libopus) has after 1000 random packets with all modes. */
    private static final int RANGES_HASH = -674274848;
    /** The same for 200 random hybrid packets. */
    private static final int HYBRID_RANGES_HASH = 401373190;
    /** The left sample in the middle of every random hybrid packet, from libopus. */
    private static final String HYBRID_REFERENCE = ""
            + "xdHQFcUWUADCWS3yRjp4AEOHLkDENvPwQQAAAMb4wOvG4heQw4rQfcRDgAC/jHxoRcs2MUEwAABG9KVdxBEAAERH64xDoIAAwf98KMQjQABD7gAAwvoAAESTgABCo5ReQEOVI8Zj6ADGQfwAQ8MAAENsAADBlWoZwgFsfES7yAnFGaAAxg9E"
            + "AEGASUJC6gAAQhAAAML4AABFa1gVRWd6isZJHABGu74AxM6gAD+AAADAjuNGxTZAAMUTRkfFo5AAQ15iiUNcAABCNQAjQ+MJI8bhTABDGChHQ4+AAMYCXADF9lCnwgj7d0MUAADDyn0pREtSJUXC2YrFiSctQvnrnMXOSABFkLIQwQCZm8NU"
            + "BPTEW4AAwfMMtkONg/BDAAAAxAGAAEaxAAJCb8PywtQAAMLEAADGaMgARNyPsMM09CpG//4ARlf3SMObydq/0SWAwojn7MPpgABG8h4ARv/+AEWtyAAPBzi0RGnAAEU/ZlHC2eB8QtoAAEM3AABGvBYOROzAAMVdQADGBJwwxCOivMQIwABC"
            + "RU75vwShgEQXhTdEW4vARRcNvkRDQABByAAAQcAAAMVHrndE0qAARMSgAESP+FRG8OQAwQx8SUHgx1lFRvnyw5eAAMIiBPVEuiAAxOG2YcUzUABEp/3vxiwsx0VMUABF7ai2xX0KlMQrwABEA7mcxN9AAMF4Qs3CrgAAwsIAAEAAAABFoTwS"
            + "xqDmncNgWeXGECdWxbQf4cUEcx5DMwAAw1kAAMWiYADG//oRRv/8XcMgtHhG564AQeAAAMbELgDDhzmsRAOAAEb2EABFhK1lxk8cAEKa4x1CyeN3wqgAAEJQAADFXZjiw8pSc0KmMzXFMgAAwJX8LMGxdJdCqgAARRMQAMDNmDjCMccWxZhQ"
            + "AMJJV4hED5qVwe3Do0FwALFBsAAAwagAAEGIAADF0p4vQ8PiAsO1gADCCjjyQxp318QEE8ZB0AAAQzr/w0UhkABCrD29Qt4AAEOn9rFDkQAAw5gAAEIIBQXCUAAARq7XwkG/6QjCrPJ0wpoAAMSIIABG/KAAxngwAEaRoO8=";

    private final FrameDecoder decoder = new FrameDecoder(2);

    /**
     * Random packets use all values and modes, also the ones that say that something is redundant or broken.
     */
    @Test
    void randomPacketsHaveTheRightFinalRanges() {
        List<Integer> ranges = new ArrayList<>();
        for (byte[] packet : randomPackets(1L, 1000, 0, 32)) {
            this.decode(packet);
            ranges.add(this.decoder.getFinalRange());
        }
        assertEquals(RANGES_HASH, ranges.hashCode());
    }

    @Test
    void randomHybridPacketsMatchReferenceDecoder() {
        ByteBuffer reference = ByteBuffer.wrap(Base64.getDecoder().decode(HYBRID_REFERENCE));
        List<Integer> ranges = new ArrayList<>();
        for (byte[] packet : randomPackets(2L, 200, 12, 4)) {
            int samples = this.decode(packet);
            // They are much louder than real ones, and the rounding errors belong to the loudest parts
            float peak = 0.0F;
            for (int i = 0; i < samples; i++) peak = Math.max(peak, Math.abs(this.decoder.output[0][i]));
            assertEquals(reference.getFloat(), this.decoder.output[0][samples / 2], (peak * 1.0e-5F) + 1.0F, "Packet " + ranges.size());
            ranges.add(this.decoder.getFinalRange());
        }
        assertEquals(HYBRID_RANGES_HASH, ranges.hashCode());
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
        return Arrays.stream(this.decoder.output).map(channel -> Arrays.copyOf(channel, samples)).toArray(float[][]::new);
    }

    private static List<byte[]> randomPackets(long seed, int count, int firstConfiguration, int configurations) {
        Random random = new Random(seed);
        List<byte[]> packets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            byte[] packet = new byte[3 + random.nextInt(200)];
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
        this.decoder.decode(packet, 1, packet.length - 1, configuration, ((packet[0] & 4) != 0) ? 2 : 1);
        return configuration.samples();
    }

}
