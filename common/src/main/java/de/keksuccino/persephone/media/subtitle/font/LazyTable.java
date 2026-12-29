package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A part of a font file that gets read piece by piece. Every read of the file gets a complete block, because jumping to a position takes much longer than reading a bit more there. Blocks stay in the memory as long as
 * they get used often. Not made for several threads.
 */
final class LazyTable {

    /** For the glyphs of large fonts. The glyphs of a text in the same script are often close to each other. */
    private static final int BLOCK_SIZE = 64 * 1024;
    /** Tables up to this size are a single block, so the usual small fonts only need one read for all of their glyphs. */
    private static final int WHOLE_SIZE = 512 * 1024;
    private static final int MAX_BLOCKS = 32;

    private final FontSource source;
    private final long offset;
    private final int length;
    private final int blockSize;
    private final Map<Integer, byte[]> blocks = new LinkedHashMap<>(16, 0.75F, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, byte[]> eldest) {
            return this.size() > MAX_BLOCKS;
        }

    };

    LazyTable(@NotNull FontSource source, long offset, int length) {
        this(source, offset, length, (length <= WHOLE_SIZE) ? Math.max(1, length) : BLOCK_SIZE);
    }

    LazyTable(@NotNull FontSource source, long offset, int length, int blockSize) {
        this.source = source;
        this.offset = offset;
        this.length = length;
        this.blockSize = blockSize;
    }

    int length() {
        return this.length;
    }

    /**
     * Reads a part of the table. The result is shorter if the table ends before.
     */
    @NotNull
    FontTable read(int start, int size) throws IOException {
        if (start < 0 || size <= 0 || start >= this.length) return FontTable.EMPTY;
        size = Math.min(size, this.length - start);
        // Large parts get read directly, because the caller keeps them. Fonts in the memory don't need a second copy
        if (size > this.blockSize || this.source instanceof MemoryFontSource) return new FontTable(this.source.read(this.offset + start, size));
        int block = start / this.blockSize;
        int blockOffset = start - block * this.blockSize;
        byte[] first = this.getBlock(block);
        if (blockOffset == 0 && size == first.length) return new FontTable(first);
        byte[] data = new byte[size];
        int available = Math.min(size, first.length - blockOffset);
        System.arraycopy(first, blockOffset, data, 0, available);
        if (available < size) System.arraycopy(this.getBlock(block + 1), 0, data, available, size - available);
        return new FontTable(data);
    }

    private byte @NotNull [] getBlock(int index) throws IOException {
        byte[] block = this.blocks.get(index);
        if (block == null) {
            int start = index * this.blockSize;
            block = this.source.read(this.offset + start, Math.min(this.blockSize, this.length - start));
            this.blocks.put(index, block);
        }
        return block;
    }

}
