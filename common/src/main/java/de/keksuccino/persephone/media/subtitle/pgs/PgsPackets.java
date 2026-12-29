package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;

/**
 * Tells about packets of a PGS track in a video file without decoding them. Every packet is one display set: segments in a row, each with its type (1 byte), its size (2 bytes) and its content. The "PG" heads with
 * the times that segments have in ".sup" files are missing there.
 */
public final class PgsPackets {

    private PgsPackets() {
    }

    /**
     * If decoding can start at this packet. All others can use images and colors of the packets before them, back to the last independent one. The first 11 bytes of the packet are enough to tell this.
     */
    public static boolean isIndependent(byte @NotNull [] data, int offset, int size) {
        SegmentReader segment = new SegmentReader(data, offset, size);
        return segment.next() && segment.type == SegmentReader.COMPOSITION && Composition.readState(segment) != Composition.NORMAL;
    }

}
