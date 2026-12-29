package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * A table of a font, or another part of its file, with big-endian numbers. Everything behind the end reads as 0, so broken offsets and cut off tables never cause exceptions.
 */
@ApiStatus.Internal
public final class FontTable {

    /** Stands for a missing table. */
    static final FontTable EMPTY = new FontTable(new byte[0]);

    private final byte[] data;

    public FontTable(byte @NotNull [] data) {
        this.data = data;
    }

    public int length() {
        return this.data.length;
    }

    /**
     * The bytes of the table, not a copy.
     */
    public byte @NotNull [] getData() {
        return this.data;
    }

    /**
     * Copies a part of the table. The result is shorter if the table ends before.
     */
    @NotNull
    FontTable slice(int start, int length) {
        if (start < 0 || length <= 0 || start >= this.data.length) return EMPTY;
        return new FontTable(Arrays.copyOfRange(this.data, start, start + Math.min(length, this.data.length - start)));
    }

    public int u8(int offset) {
        return (offset >= 0 && offset < this.data.length) ? this.data[offset] & 0xFF : 0;
    }

    public int s8(int offset) {
        return (offset >= 0 && offset < this.data.length) ? this.data[offset] : 0;
    }

    public int u16(int offset) {
        // Everything after the last possible start is out of range, and negative offsets are huge when they are unsigned
        return (offset >= 0 && offset < this.data.length - 1) ? (this.data[offset] & 0xFF) << 8 | this.data[offset + 1] & 0xFF : 0;
    }

    public int s16(int offset) {
        return (short) this.u16(offset);
    }

    public int u24(int offset) {
        return (offset >= 0 && offset < this.data.length - 2) ? (this.data[offset] & 0xFF) << 16 | (this.data[offset + 1] & 0xFF) << 8 | this.data[offset + 2] & 0xFF : 0;
    }

    /**
     * 32 bits. Values above the range of an int are negative, which makes broken offsets fail the checks of the other methods.
     */
    public int i32(int offset) {
        return (offset >= 0 && offset < this.data.length - 3) ? (this.data[offset] & 0xFF) << 24 | (this.data[offset + 1] & 0xFF) << 16 | (this.data[offset + 2] & 0xFF) << 8 | this.data[offset + 3] & 0xFF : 0;
    }

}
