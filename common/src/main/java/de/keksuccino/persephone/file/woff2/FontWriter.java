package de.keksuccino.persephone.file.woff2;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Collects the data of a normal font file, with big-endian numbers. If the expected size was right, everything gets written to its final place only once.<br><br>
 *
 * Always call {@link #reserve} before writing, because the write methods never make the array larger. Without it, they can fail with an {@link IndexOutOfBoundsException}, which looks like a broken
 * font to the {@link Woff2Reader}. Reserving can replace {@link #data}, so never keep the old array in a variable.
 */
final class FontWriter {

    private final int maxSize;
    byte[] data;
    int position;

    FontWriter(int expectedSize, int maxSize) {
        this.data = new byte[Math.min(expectedSize, maxSize)];
        this.maxSize = maxSize;
    }

    /**
     * Makes sure that there is space for more bytes at the current position, and for the empty ones that {@link #align()} adds behind them.
     */
    void reserve(int length) throws IOException {
        long size = ((long) this.position + length + 3L) & ~3L;
        if (size <= this.data.length) return;
        if (size > this.maxSize) throw Woff2Reader.createSizeException();
        this.data = Arrays.copyOf(this.data, (int) Math.min(this.maxSize, Math.max(size, this.data.length * 3L / 2L)));
    }

    void writeShort(int value) {
        ByteAccess.BIG_ENDIAN_SHORTS.set(this.data, this.position, (short) value);
        this.position += 2;
    }

    void writeInt(int value) {
        ByteAccess.BIG_ENDIAN_INTS.set(this.data, this.position, value);
        this.position += 4;
    }

    void writeBytes(byte @NotNull [] source, int offset, int length) {
        System.arraycopy(source, offset, this.data, this.position, length);
        this.position += length;
    }

    /**
     * Adds zeros up to the next multiple of 4, because everything has to start there.
     */
    void align() {
        while ((this.position & 3) != 0) {
            this.data[this.position++] = 0;
        }
    }

    int getShort(int offset) {
        return (short) ByteAccess.BIG_ENDIAN_SHORTS.get(this.data, offset);
    }

    int getInt(int offset) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, offset);
    }

    void setInt(int offset, int value) {
        ByteAccess.BIG_ENDIAN_INTS.set(this.data, offset, value);
    }

    /**
     * The checksum that font files have for their tables: the sum of all numbers with 4 bytes.
     */
    int calculateChecksum(int offset, int length) {
        int sum = 0;
        int end = offset + ((length + 3) & ~3);
        for (int i = offset; i < end; i += 4) {
            sum += (int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, i);
        }
        return sum;
    }

    /**
     * The finished file.
     */
    byte @NotNull [] finish() {
        return (this.position == this.data.length) ? this.data : Arrays.copyOf(this.data, this.position);
    }

}
