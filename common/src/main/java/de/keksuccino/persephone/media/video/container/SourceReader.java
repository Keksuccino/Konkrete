package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * Reads parts of a {@link ByteSource} completely, no matter in how many pieces they arrive. The base for the readers of the single containers.
 */
@ApiStatus.Internal
public class SourceReader {

    /** Without a known file size, arrays start with this size and only grow while there really is data for them. */
    private static final int UNCHECKED_ARRAY_SIZE = 1024 * 1024;

    private final ByteSource source;
    private long limit = Long.MAX_VALUE;

    public SourceReader(@NotNull ByteSource source) {
        this.source = source;
    }

    /**
     * Nothing behind this position belongs to the video.
     */
    public final void setLimit(long limit) {
        this.limit = limit;
    }

    /**
     * End of the video data, or {@link Long#MAX_VALUE} as long as nobody knows it.
     */
    public final long getEnd() throws IOException {
        long size = this.source.size();
        return (size < 0) ? this.limit : Math.min(size, this.limit);
    }

    /**
     * Up to which position everything can get read without waiting, starting at the given position. That's {@link #getEnd()} if nothing is missing.
     */
    public final long getAvailableEnd(long position) throws IOException {
        long available = this.source.available(position);
        long end = this.getEnd();
        return (available >= end - position) ? end : position + available;
    }

    /**
     * Reads bytes into a new array of exactly that size.
     *
     * @return NULL if the video ends before.
     */
    public final byte @Nullable [] readBytes(long position, int size) throws IOException {
        long end = this.getEnd();
        if (size > end - position) return null;
        byte[] data = new byte[(end == Long.MAX_VALUE) ? Math.min(size, UNCHECKED_ARRAY_SIZE) : size];
        int length = 0;
        while (true) {
            length += this.read(position + length, data, length, data.length - length);
            if (length < data.length) return null;
            if (length == size) return data;
            data = Arrays.copyOf(data, (int) Math.min(size, data.length * 2L));
        }
    }

    /**
     * Fills the array as far as possible.
     *
     * @return How many bytes got read. Less than the length only at the end of the video.
     */
    public final int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        int total = 0;
        while (total < length) {
            int count = this.source.read(position + total, target, offset + total, length - total);
            if (count <= 0) break;
            total += count;
        }
        return total;
    }

    /**
     * Reads only as much as the source has at once. Returns 0 or less at the end of the video.
     */
    public final int readSome(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        return this.source.read(position, target, offset, length);
    }

}
