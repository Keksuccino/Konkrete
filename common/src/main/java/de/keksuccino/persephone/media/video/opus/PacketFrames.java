package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * Splits a packet into its frames (RFC 6716, section 3). Can be used again for the next packet.
 */
final class PacketFrames {

    /** 120 ms with frames of 2.5 ms. */
    private static final int MAX_COUNT = 48;
    private static final int MAX_FRAME_SIZE = 1275;

    int count;
    final int[] offsets = new int[MAX_COUNT];
    final int[] sizes = new int[MAX_COUNT];
    private byte[] data;
    /** The next byte of the header. */
    private int position;
    /** Where the frames end and the padding starts. */
    private int end;

    /**
     * Finds the frames of a packet and checks all requirements of section 3.4. The comments tell their numbers.
     *
     * @return False if the packet is broken.
     */
    boolean read(byte @NotNull [] data, int offset, int size) {
        // R1, R5 and that packets with code 3 have a second byte
        if (OpusPackets.getSamples(data, offset, size) == 0) return false;
        this.data = data;
        this.position = offset + 1;
        this.end = offset + size;
        return switch (data[offset] & 3) {
            case 0 -> this.setEqualSizes(1);
            case 1 -> this.setEqualSizes(2);
            case 2 -> this.readSizes(2);
            default -> {
                int header = data[this.position++];
                if (((header & 0x40) != 0) && !this.skipPadding()) yield false;
                yield ((header & 0x80) != 0) ? this.readSizes(header & 0x3F) : this.setEqualSizes(header & 0x3F);
            }
        };
    }

    /**
     * The padding is at the end of the packet, only its size is here. 255 stands for 254 bytes, and that the size goes on with the next byte.
     */
    private boolean skipPadding() {
        int value;
        do {
            // R6 and R7. The end only moves down, so the size can't overflow
            if (this.position >= this.end) return false;
            value = this.data[this.position++] & 0xFF;
            this.end -= Math.min(value, 254);
        } while (value == 255);
        return this.position <= this.end;
    }

    /**
     * R2, R3 and R6.
     */
    private boolean setEqualSizes(int count) {
        int size = (this.end - this.position) / count;
        if ((size > MAX_FRAME_SIZE) || ((size * count) != (this.end - this.position))) return false;
        for (int i = 0; i < count; i++) this.sizes[i] = size;
        return this.setOffsets(count);
    }

    /**
     * R2, R4 and R7. The last frame has no size, it gets everything that is left.
     */
    private boolean readSizes(int count) {
        int total = 0;
        for (int i = 0; i < (count - 1); i++) {
            // Section 3.2.1
            if (this.position >= this.end) return false;
            int size = this.data[this.position++] & 0xFF;
            if (size >= 252) {
                if (this.position >= this.end) return false;
                size += (this.data[this.position++] & 0xFF) * 4;
            }
            this.sizes[i] = size;
            total += size;
        }
        int lastSize = this.end - this.position - total;
        if ((lastSize < 0) || (lastSize > MAX_FRAME_SIZE)) return false;
        this.sizes[count - 1] = lastSize;
        return this.setOffsets(count);
    }

    private boolean setOffsets(int count) {
        this.count = count;
        int offset = this.position;
        for (int i = 0; i < count; i++) {
            this.offsets[i] = offset;
            offset += this.sizes[i];
        }
        return true;
    }

}
