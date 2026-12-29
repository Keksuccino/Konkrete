package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.av1.header.ObuParser;
import org.jetbrains.annotations.NotNull;

/**
 * Finds out from the start of a video packet if decoding can start there. What the file says about that isn't enough: a missing list of key frames means that every sample is one, and some programs forget
 * to write it or leave it empty. Going to a packet that isn't a real key frame would freeze the picture until the next real one.
 */
final class KeyFrames {

    /** Enough for everything that AV1 packets normally have in front of their first frame. The other codecs only need one byte. */
    static final int MAX_START_SIZE = 64;

    private KeyFrames() {
    }

    /**
     * How many bytes of a packet {@link #isPossible} needs.
     */
    static int getStartSize(@NotNull VideoCodec codec) {
        return (codec == VideoCodec.AV1) ? MAX_START_SIZE : 1;
    }

    /**
     * Returns FALSE if the packet isn't a key frame.
     *
     * @param start The first bytes of the packet.
     * @param size How many of them there are, at least 1.
     */
    static boolean isPossible(@NotNull VideoCodec codec, byte @NotNull [] start, int size) {
        return switch (codec) {
            case AV1 -> isAv1Possible(start, size);
            // The uncompressed header (VP9 specification, section 6.2) starts with a marker and the profile. Behind them are show_existing_frame and frame_type, which have to be 0. Profile 3 has one more bit in
            // front of them.
            case VP9 -> (start[0] & (((start[0] & 0x30) == 0x30) ? 0x06 : 0x0C)) == 0;
            // The lowest bit of the frame tag (RFC 6386, section 9.1)
            case VP8 -> (start[0] & 1) == 0;
        };
    }

    /**
     * The first frame has to be a key frame that is visible (AV1 Codec ISO Media File Format Binding, section 2.4). Goes from OBU to OBU (AV1 specification, section 5.3) until there is one with a frame.
     */
    private static boolean isAv1Possible(byte[] start, int size) {
        long position = 0;
        while (position < size) {
            int header = start[(int) position];
            // Broken, the first bit is always 0
            if (header < 0) return true;
            int type = header >> 3;
            boolean hasExtension = (header & 0x04) != 0;
            boolean hasSize = (header & 0x02) != 0;
            position += hasExtension ? 2 : 1;
            // Without a size, it goes on up to the end of the packet
            long payloadSize = hasSize ? 0 : Integer.MAX_VALUE;
            for (int shift = 0, next = 0x80; hasSize && (next & 0x80) != 0 && shift < 56 && position < size; shift += 7) {
                next = start[(int) position++];
                payloadSize |= (next & 0x7FL) << shift;
            }
            if (position >= size) return true;
            int payload = start[(int) position];
            // show_existing_frame, 2 bits for frame_type and show_frame
            if (type == ObuParser.OBU_FRAME || type == ObuParser.OBU_FRAME_HEADER) return (payload & 0xF0) == 0x10;
            // With reduced_still_picture_header, all frames are key frames and don't have these bits
            if (type == ObuParser.OBU_SEQUENCE_HEADER && (payload & 0x08) != 0) return true;
            position += payloadSize;
        }
        return true;
    }

}
