package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * A huge file that only consists of zeros, with a few small parts in between that exist in memory.
 */
public final class SparseSource implements ByteSource {

    /** Nobody needs that much of such a file. Without the limit, a demuxer that searches through all of it would make a test run for minutes before it fails. */
    private static final long MAX_BYTES_READ = 200_000_000;

    private final TreeMap<Long, byte[]> parts = new TreeMap<>();
    private long size;
    /** How many bytes are there already. */
    public long downloaded = Long.MAX_VALUE;
    /** How many bytes got read so far. */
    public long bytesRead;

    /**
     * Adds a part behind the end.
     */
    public void add(byte @NotNull [] part) {
        this.parts.put(this.size, part);
        this.size += part.length;
    }

    /**
     * Adds zeros behind the end.
     */
    public void addZeros(long count) {
        this.size += count;
    }

    @Override
    public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        if (position >= this.size) return -1;
        if (position >= this.downloaded) throw new IOException("aborted");
        int count = (int) Math.min(length, Math.min(this.size, this.downloaded) - position);
        this.bytesRead += count;
        if (this.bytesRead > MAX_BYTES_READ) throw new AssertionError("Too many bytes");
        Arrays.fill(target, offset, offset + count, (byte) 0);
        for (Map.Entry<Long, byte[]> part : this.parts.headMap(position + count, false).descendingMap().entrySet()) {
            byte[] data = part.getValue();
            long start = Math.max(position, part.getKey());
            long end = Math.min(position + count, part.getKey() + data.length);
            if (start < end) System.arraycopy(data, (int) (start - part.getKey()), target, offset + (int) (start - position), (int) (end - start));
            if (part.getKey() + data.length <= position) break;
        }
        return count;
    }

    @Override
    public long size() {
        return this.size;
    }

    @Override
    public long available(long position) {
        return Math.max(0L, this.downloaded - position);
    }

    @Override
    public void close() {
    }

}
