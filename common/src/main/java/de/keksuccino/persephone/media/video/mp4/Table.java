package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * A list of entries with the same size somewhere in the file. The lists of long videos have millions of entries, so only a small part of them is in memory. Every table has a block of its own for that:
 * the source only reads ahead at one place, and playing a video jumps between its tables and its data all the time.<br>
 * The number of entries comes from the file, but it's never larger than what fits into the box of the table. Whoever creates a table has to make sure that the box doesn't go on behind the end of the
 * file, because nobody should go through billions of entries that don't exist.
 */
final class Table {

    private static final int BLOCK_SIZE = 16 * 1024;
    private static final byte[] EMPTY = new byte[0];

    private final BoxReader reader;
    private long position;
    private int entrySize = 1;
    private int size;
    /** The part of the table that is in memory. */
    private byte[] block = EMPTY;
    private int blockStart;
    private int blockEnd;

    /**
     * Creates an empty table.
     */
    Table(@NotNull BoxReader reader) {
        this.reader = reader;
    }

    /**
     * @param position Where the first entry starts.
     * @param end End of the box that contains the table.
     * @param size How many entries the file claims to have.
     */
    Table(@NotNull BoxReader reader, long position, long end, int entrySize, long size) {
        this(reader);
        this.set(position, end, entrySize, size);
    }

    /**
     * Turns this into another table, but keeps the memory. See {@link #Table(BoxReader, long, long, int, long)}.
     */
    void set(long position, long end, int entrySize, long size) {
        this.position = position;
        this.entrySize = entrySize;
        this.size = (int) Math.max(0, Math.min(Math.min(size, Integer.MAX_VALUE), (end - position) / entrySize));
        this.blockStart = 0;
        this.blockEnd = 0;
    }

    int size() {
        return this.size;
    }

    int getByte(int index) throws IOException {
        return this.getBlock(index)[(index - this.blockStart) * this.entrySize] & 0xFF;
    }

    /**
     * Unsigned, so 0 to 65535.
     */
    int getShort(int index) throws IOException {
        return BoxReader.getShort(this.getBlock(index), (index - this.blockStart) * this.entrySize);
    }

    /**
     * @param offset Position of the value inside of the entry.
     */
    int getInt(int index, int offset) throws IOException {
        return BoxReader.getInt(this.getBlock(index), (index - this.blockStart) * this.entrySize + offset);
    }

    long getLong(int index, int offset) throws IOException {
        return BoxReader.getLong(this.getBlock(index), (index - this.blockStart) * this.entrySize + offset);
    }

    /**
     * Returns the index of the last entry that isn't larger than the value, or -1 if there is none. Only for tables whose entries start with an unsigned number and are sorted by it.
     *
     * @param large If the number has 64 bits instead of 32.
     */
    int findLast(long value, boolean large) throws IOException {
        int low = -1;
        int high = this.size;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            long entry = large ? this.getLong(middle, 0) : (this.getInt(middle, 0) & 0xFFFFFFFFL);
            if (entry <= value) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    int getEntrySize() {
        return this.entrySize;
    }

    /**
     * How many entries a block has. Only the last one can have less.
     */
    int getBlockSize() {
        return BLOCK_SIZE / this.entrySize;
    }

    /**
     * Returns the part of the table that contains the entry. It gets replaced as soon as somebody asks for an entry outside of it.
     */
    byte @NotNull [] getBlock(int index) throws IOException {
        if (index < this.blockStart || index >= this.blockEnd) this.readBlock(index);
        return this.block;
    }

    /**
     * Index of the first entry in the current block.
     */
    int getBlockStart() {
        return this.blockStart;
    }

    /**
     * Index of the first entry behind the current block.
     */
    int getBlockEnd() {
        return this.blockEnd;
    }

    private void readBlock(int index) throws IOException {
        // Blocks always start at the same places, so going back a bit doesn't have to read anything
        int start = index - index % this.getBlockSize();
        int end = Math.min(this.size, start + this.getBlockSize());
        int bytes = (end - start) * this.entrySize;
        // Stays empty if the read fails
        this.blockEnd = 0;
        if (this.block.length < bytes) this.block = new byte[bytes];
        int length = this.reader.read(this.position + (long) start * this.entrySize, this.block, 0, bytes);
        if (length < bytes) Arrays.fill(this.block, length, bytes, (byte) 0);
        this.blockStart = start;
        this.blockEnd = end;
    }

}
