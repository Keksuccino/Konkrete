package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * Splits a packet into its frames (RFC 6716, section 3). Can be used again for the next packet.<br><br>
 *
 * Surround sound has several packets behind each other. All of them except for the last one use the self-delimiting format (appendix B): they have one more frame size, so their end is known.
 */
final class PacketFrames {

    /** 120 ms with frames of 2.5 ms. */
    private static final int MAX_COUNT = 48;
    private static final int MAX_FRAME_SIZE = 1275;

    int count;
    final int[] offsets = new int[MAX_COUNT];
    final int[] sizes = new int[MAX_COUNT];
    /** Where the packet ends, including its padding. In the normal format, that's always the end of the data. */
    int packetEnd;
    private byte[] data;
    private boolean selfDelimiting;
    /** The next byte of the header. */
    private int position;
    /** The frames have to end here or before. */
    private int end;
    /** Number of bytes behind the frames that don't have a meaning. */
    private int padding;

    /**
     * Finds the frames of a packet and checks all requirements of section 3.4. The comments tell their numbers.
     *
     * @param size Size of the packet. If it's self-delimiting, there can be more data behind it.
     * @return False if the packet is broken.
     */
    boolean read(byte @NotNull [] data, int offset, int size, boolean selfDelimiting) {
        // R1, R5 and that packets with code 3 have a second byte
        if (OpusPackets.getSamples(data, offset, size) == 0) return false;
        this.data = data;
        this.selfDelimiting = selfDelimiting;
        this.position = offset + 1;
        this.end = offset + size;
        this.padding = 0;
        return switch (data[offset] & 3) {
            case 0 -> this.readEqualSizes(1);
            case 1 -> this.readEqualSizes(2);
            case 2 -> this.readSizes(2);
            default -> {
                int header = data[this.position++];
                if (((header & 0x40) != 0) && !this.readPadding()) yield false;
                yield ((header & 0x80) != 0) ? this.readSizes(header & 0x3F) : this.readEqualSizes(header & 0x3F);
            }
        };
    }

    /**
     * The padding is at the end of the packet, only its size is here. 255 stands for 254 bytes, and that the size goes on with the next byte.
     */
    private boolean readPadding() {
        int value;
        do {
            // R6 and R7. The end moves down with every byte, so the size can't overflow
            if (this.position >= this.end) return false;
            value = this.data[this.position++] & 0xFF;
            this.padding += Math.min(value, 254);
            this.end -= Math.min(value, 254);
        } while (value == 255);
        return this.position <= this.end;
    }

    /**
     * For packets whose frames all have the same size (requirements R2, R3 and R6 of section 3.4). Only the self-delimiting format stores it.
     *
     * @return False if the bytes of the packet can't be split into that many frames, or if the frames are too large.
     */
    private boolean readEqualSizes(int count) {
        int size = this.selfDelimiting ? this.readSize() : ((this.end - this.position) / count);
        if ((size < 0) || (size > MAX_FRAME_SIZE)) return false;
        for (int i = 0; i < count; i++) this.sizes[i] = size;
        return this.setOffsets(count);
    }

    /**
     * For packets whose frames have different sizes. The sizes are at the start of the packet. Only the self-delimiting format has the one of the last frame, otherwise that gets everything that is left
     * (requirements R2, R4 and R7 of section 3.4).
     *
     * @return False if the frames don't fit into the packet, or if the last one is too large.
     */
    private boolean readSizes(int count) {
        int storedSizes = this.selfDelimiting ? count : (count - 1);
        int total = 0;
        for (int i = 0; i < storedSizes; i++) {
            int size = this.readSize();
            if (size < 0) return false;
            this.sizes[i] = size;
            total += size;
        }
        if (!this.selfDelimiting) this.sizes[count - 1] = this.end - this.position - total;
        int lastSize = this.sizes[count - 1];
        return (lastSize >= 0) && (lastSize <= MAX_FRAME_SIZE) && this.setOffsets(count);
    }

    /**
     * Reads the size of a frame, which has one or two bytes (section 3.2.1).
     *
     * @return Up to 1275, or -1 if the packet ends before.
     */
    private int readSize() {
        if (this.position >= this.end) return -1;
        int size = this.data[this.position++] & 0xFF;
        if (size < 252) return size;
        if (this.position >= this.end) return -1;
        return size + ((this.data[this.position++] & 0xFF) * 4);
    }

    /**
     * Puts the frames behind each other.
     *
     * @return False if they don't end where they have to.
     */
    private boolean setOffsets(int count) {
        this.count = count;
        int offset = this.position;
        for (int i = 0; i < count; i++) {
            this.offsets[i] = offset;
            offset += this.sizes[i];
        }
        this.packetEnd = offset + this.padding;
        return this.selfDelimiting ? (offset <= this.end) : (offset == this.end);
    }

}
