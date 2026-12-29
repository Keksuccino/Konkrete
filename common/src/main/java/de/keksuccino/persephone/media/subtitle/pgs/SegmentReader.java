package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;

/**
 * Goes through the segments of a display set, which are stored one after another. Every segment has a head of 3 bytes: its type and the size of its content.
 */
final class SegmentReader {

    /** Defines some or all colors of a palette. */
    static final int PALETTE = 0x14;
    /** An image, or a part of it. */
    static final int OBJECT = 0x15;
    /** What is on the screen. The first segment of every display set. */
    static final int COMPOSITION = 0x16;
    /** The areas of the screen that images can be in. */
    static final int WINDOWS = 0x17;
    /** The last segment of every display set, without content. */
    static final int END = 0x80;

    static final int HEAD_SIZE = 3;

    final byte[] data;
    private final int dataEnd;
    /** Type of the current segment. */
    int type;
    /** Where the content of the current segment starts in the {@link #data}. */
    int start;
    /** The end of the content. Can be earlier than the segment says if the data is cut off. */
    int end;

    SegmentReader(byte @NotNull [] data, int offset, int size) {
        this.data = data;
        this.end = offset;
        this.dataEnd = offset + size;
    }

    /**
     * Goes to the next segment. Returns FALSE if there is none.
     */
    boolean next() {
        int head = this.end;
        if (this.dataEnd - head < HEAD_SIZE) return false;
        this.type = this.data[head] & 0xFF;
        this.start = head + HEAD_SIZE;
        this.end = Math.min(this.start + readShort(this.data, head + 1), this.dataEnd);
        return true;
    }

    int size() {
        return this.end - this.start;
    }

    /**
     * Reads 2 bytes of the current segment. They have to exist.
     */
    int readShort(int offset) {
        return readShort(this.data, this.start + offset);
    }

    int readByte(int offset) {
        return this.data[this.start + offset] & 0xFF;
    }

    static int readShort(byte @NotNull [] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

}
