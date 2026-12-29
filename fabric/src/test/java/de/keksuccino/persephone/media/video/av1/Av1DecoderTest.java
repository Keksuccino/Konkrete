package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.av1.header.ObuParser;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import de.keksuccino.persephone.media.video.webm.WebmColorInfo;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Av1DecoderTest extends VideoDecoderTest {

    Av1DecoderTest() {
        super(Av1Sample.ALL, Av1Sample.SCREEN, 6, Av1Sample.UNUSED_FRAMES, 9);
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder() {
        return new Av1Decoder();
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder(long maxPendingBytes) {
        return new Av1Decoder(null, WebmColorInfo.UNKNOWN, maxPendingBytes);
    }

    /** Video files have the sequence header outside of the packets too. */
    @Override
    @NotNull
    protected VideoDecoder createDecoder(@NotNull VideoSample sample) throws VideoFormatException {
        byte[] packet = sample.packets().get(0);
        ObuParser obus = new ObuParser(packet, 0, packet.length);
        while (obus.next(0)) {
            if (obus.getType() != ObuParser.OBU_SEQUENCE_HEADER) continue;
            SequenceHeader sequence = SequenceHeaderParser.parse(packet, obus.getPayloadOffset(), obus.getPayloadSize());
            return new Av1Decoder(sequence, WebmColorInfo.UNKNOWN);
        }
        throw new IllegalStateException();
    }

    /** Creates an invalid vector for an intra block copy, while the headers are still fine. */
    @Override
    protected void breakFrame(byte @NotNull [] packet) {
        packet[4] = 22;
    }

    @Test
    void aFewBytesCanNotShowAnEndlessNumberOfPictures() throws Exception {
        try (VideoDecoder decoder = this.createDecoder()) {
            boolean shown = false;
            // Not every reference slot has a frame that can get shown again
            for (int slot = 0; slot < 8; slot++) {
                submit(decoder, Av1Sample.GRAIN.packets().subList(0, 4));
                while (decoder.getPendingPictures() > 0) decoder.await(WAIT_MILLIS).release();
                // Frame headers with one byte: show_existing_frame, the slot and the end of the header
                byte[] packet = new byte[3 * 5000];
                for (int i = 0; i < packet.length; i += 3) {
                    packet[i] = 0x1A;
                    packet[i + 1] = 1;
                    packet[i + 2] = (byte) (0x88 | (slot << 4));
                }
                assertThrows(VideoFormatException.class, () -> decoder.submit(packet, 0, packet.length, 0L));
                assertTrue(decoder.getPendingPictures() < 2000);
                shown |= decoder.getPendingPictures() > 0;
                decoder.reset();
            }
            assertTrue(shown);
            assertEquals(expected(Av1Sample.GRAIN), decode(decoder, Av1Sample.GRAIN.packets()));
        }
    }

    @Test
    void unsupportedVideosSayWhy() {
        // A 10-bit 4:2:0 video and an 8-bit 4:4:4 video with a size of 16x16
        this.assertProblem(Problem.BIT_DEPTH, 10, sequenceHeader(0, true));
        this.assertProblem(Problem.CHROMA_FORMAT, "4:4:4", sequenceHeader(1, false));
    }

    /**
     * Writes a sequence header OBU with reduced_still_picture_header, the shortest kind there is.
     */
    private static byte[] sequenceHeader(int profile, boolean highBitDepth) {
        BitWriter header = new BitWriter();
        header.write(profile, 3).write(0b11, 2).write(0, 5);
        header.write(3, 4).write(3, 4).write(15, 4).write(15, 4);
        // Superblock size, filter intra, intra edge filter, super resolution, CDEF and loop restoration
        header.write(0, 6);
        header.write(highBitDepth);
        // Monochrome doesn't exist in profile 1. No color description and limited range follow, and the chroma position for 4:2:0.
        header.write(0, (profile == 1) ? 2 : 5);
        // Separate quantizers for U and V, film grain and the trailing bit
        header.write(0b001, 3);
        byte[] payload = header.toBytes();
        byte[] data = new byte[2 + payload.length];
        data[0] = 0x0A;
        data[1] = (byte) payload.length;
        System.arraycopy(payload, 0, data, 2, payload.length);
        return data;
    }

}
