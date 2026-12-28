package de.keksuccino.persephone.media.image;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;

final class MemoryImageSource implements ImageSource {

    /** Most images are smaller than this, so writing them to the drive would only be slower. */
    static final int MAX_COPY_BYTES = 1024 * 1024;

    /** NULL if the source is closed. */
    @Nullable
    private volatile byte[] bytes;

    MemoryImageSource(byte @NotNull [] bytes) {
        this.bytes = bytes;
    }

    @Override
    public int read(@NotNull ByteBuffer target, long position) throws IOException {
        byte[] bytes = this.requireOpen();
        if (position >= bytes.length) return -1;
        int count = (int) Math.min(target.remaining(), bytes.length - position);
        target.put(bytes, (int) position, count);
        return count;
    }

    @Override
    public long size() throws IOException {
        return this.requireOpen().length;
    }

    private byte @NotNull [] requireOpen() throws IOException {
        byte[] bytes = this.bytes;
        if (bytes == null) throw new ClosedChannelException();
        return bytes;
    }

    @Override
    public void close() {
        this.bytes = null;
    }

}
