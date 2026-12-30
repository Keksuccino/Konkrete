package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.header.FrameHeaderParser;
import de.keksuccino.persephone.media.video.av1.header.ObuParser;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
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
        return new Av1Decoder(null, ColorInfo.UNKNOWN, maxPendingBytes);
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
            return new Av1Decoder(sequence, ColorInfo.UNKNOWN);
        }
        throw new IllegalStateException();
    }

    /** The frames in the lower layers of a pyramid lose their filters too, see {@link SkippedFiltersTest}. */
    @Override
    protected boolean keepsReferencesExact() {
        return false;
    }

    /** Creates an invalid vector for an intra block copy, while the headers are still fine. */
    @Override
    protected void breakFrame(byte @NotNull [] packet) {
        packet[4] = 22;
    }

    /** Everything behind the end of the data would only be noise. */
    @Test
    void tilesWithoutTheirEndAreBroken() throws Exception {
        for (VideoSample sample : List.of(Av1Sample.INTER, Av1Sample.SCREEN, Av1Sample.LOSSLESS)) {
            byte[] packet = sample.packets().get(0);
            ObuParser obus = new ObuParser(packet, 0, packet.length);
            while (obus.getType() != ObuParser.OBU_FRAME) assertTrue(obus.next(0));
            int start = obus.getPayloadOffset();
            for (int size : new int[] {obus.getPayloadSize() / 2, obus.getPayloadSize() - 5}) {
                // The header of a unit is a single byte if it doesn't tell the size. Then the unit is as long as the rest of the packet.
                byte[] broken = Arrays.copyOfRange(packet, start - 1, start + size);
                broken[0] = (byte) (ObuParser.OBU_FRAME << 3);
                try (VideoDecoder decoder = this.createDecoder(sample)) {
                    VideoFormatException exception = assertThrows(VideoFormatException.class, () -> decode(decoder, List.of(broken)));
                    assertSame(VideoFormatException.Problem.BROKEN_DATA, exception.getProblem());
                    assertEquals(expected(sample), decode(decoder, sample.packets()));
                }
            }
        }
    }

    /** The frame still belongs to the old sequence. With its format, the frames of the new one couldn't use it. */
    @Test
    void aNewSequenceDropsAFrameThatStillMissesItsTiles() throws Exception {
        byte[] packet = Av1Sample.INTER.packets().get(0);
        SequenceHeader oldSequence = SequenceHeaderParser.parse(packet, find(packet, ObuParser.OBU_SEQUENCE_HEADER).getPayloadOffset(), find(packet, ObuParser.OBU_SEQUENCE_HEADER).getPayloadSize());
        ObuParser frame = find(packet, ObuParser.OBU_FRAME);
        FrameHeaderParser header = new FrameHeaderParser();
        header.parse(packet, frame.getPayloadOffset(), frame.getPayloadSize(), oldSequence, new FrameHeader[8], 0, 0);
        List<byte[]> newVideo = Av1Sample.FULL_CHROMA.packets();
        ObuParser newSequence = find(newVideo.get(0), ObuParser.OBU_SEQUENCE_HEADER);
        ByteArrayOutputStream mixed = new ByteArrayOutputStream();
        writeUnit(mixed, ObuParser.OBU_SEQUENCE_HEADER, packet, find(packet, ObuParser.OBU_SEQUENCE_HEADER).getPayloadOffset(), find(packet, ObuParser.OBU_SEQUENCE_HEADER).getPayloadSize());
        writeUnit(mixed, ObuParser.OBU_FRAME_HEADER, packet, frame.getPayloadOffset(), header.getEndOffset() - frame.getPayloadOffset());
        int tiles = mixed.size();
        writeUnit(mixed, ObuParser.OBU_TILE_GROUP, packet, header.getEndOffset(), (frame.getPayloadOffset() + frame.getPayloadSize()) - header.getEndOffset());
        try (VideoDecoder decoder = this.createDecoder()) {
            // Without the new sequence in between, it's a normal frame
            assertEquals(1, decode(decoder, List.of(mixed.toByteArray())).pictures());
            ByteArrayOutputStream broken = new ByteArrayOutputStream();
            broken.write(mixed.toByteArray(), 0, tiles);
            writeUnit(broken, ObuParser.OBU_SEQUENCE_HEADER, newVideo.get(0), newSequence.getPayloadOffset(), newSequence.getPayloadSize());
            broken.write(mixed.toByteArray(), tiles, mixed.size() - tiles);
            decoder.reset();
            List<byte[]> packets = new ArrayList<>(newVideo.subList(1, newVideo.size()));
            packets.add(0, broken.toByteArray());
            Result result = decode(decoder, packets);
            // The new video only starts with its next key frame, like without the mixed packet
            decoder.reset();
            assertEquals(decode(decoder, newVideo.subList(1, newVideo.size())), result);
            assertEquals(expected(Av1Sample.FULL_CHROMA), decode(decoder, newVideo));
        }
    }

    @NotNull
    private static ObuParser find(byte @NotNull [] packet, int type) throws VideoFormatException {
        ObuParser obus = new ObuParser(packet, 0, packet.length);
        while (obus.next(0)) {
            if (obus.getType() == type) return obus;
        }
        throw new IllegalStateException();
    }

    private static void writeUnit(@NotNull ByteArrayOutputStream out, int type, byte @NotNull [] data, int offset, int size) {
        // The second bit says that the size follows, 7 bits per byte
        out.write((type << 3) | 2);
        int rest = size;
        for (; rest > 0x7F; rest >>= 7) out.write((rest & 0x7F) | 0x80);
        out.write(rest);
        out.write(data, offset, size);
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

}
