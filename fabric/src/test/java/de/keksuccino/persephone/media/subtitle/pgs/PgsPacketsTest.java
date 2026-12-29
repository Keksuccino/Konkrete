package de.keksuccino.persephone.media.subtitle.pgs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgsPacketsTest {

    @Test
    void onlyNormalDisplaySetsDependOnOthers() {
        assertFalse(isIndependent(PgsWriter.NORMAL, 100));
        assertTrue(isIndependent(PgsWriter.ACQUISITION_POINT, 100));
        assertTrue(isIndependent(PgsWriter.EPOCH_START, 100));
        assertTrue(isIndependent(PgsWriter.EPOCH_CONTINUE, 100));
    }

    @Test
    void elevenBytesAreEnough() {
        assertTrue(isIndependent(PgsWriter.EPOCH_START, 11));
        for (int size = 0; size < 11; size++) assertFalse(isIndependent(PgsWriter.EPOCH_START, size));
    }

    @Test
    void otherSegmentsAreNotIndependent() {
        byte[] data = new PgsWriter(0).palette(0, 1, PgsWriter.WHITE, PgsWriter.WHITE, PgsWriter.WHITE).toPacket();
        assertEquals(0x14, data[0]);
        assertFalse(PgsPackets.isIndependent(data, 0, data.length));
    }

    /**
     * The packet starts at the third byte of the array.
     */
    private static boolean isIndependent(int state, int maxSize) {
        byte[] packet = PgsWriter.rectangle(0, state, 0, 0, 4, 4, PgsWriter.WHITE).toPacket();
        byte[] data = new byte[packet.length + 2];
        System.arraycopy(packet, 0, data, 2, packet.length);
        return PgsPackets.isIndependent(data, 2, Math.min(packet.length, maxSize));
    }

}
