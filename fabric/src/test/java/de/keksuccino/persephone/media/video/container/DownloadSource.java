package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Objects;

/**
 * Contains only the start of a file. Reads behind it fail like a waiting read that another thread aborts.
 */
public final class DownloadSource implements ByteSource {

    private final byte[] data;
    /** How many bytes are there already. */
    public int downloaded;
    /** If the size of the file is known before everything is downloaded. */
    public boolean knownSize = true;

    public DownloadSource(byte @NotNull [] data) {
        this.data = data;
    }

    @Override
    public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        // Sources that use the classes of the JDK throw this too
        Objects.checkFromIndexSize(offset, length, target.length);
        if (position >= this.data.length) return -1;
        if (position >= this.downloaded) throw new IOException("aborted");
        int count = (int) Math.min(length, this.downloaded - position);
        System.arraycopy(this.data, (int) position, target, offset, count);
        return count;
    }

    @Override
    public long size() {
        return this.knownSize ? this.data.length : -1;
    }

    @Override
    public long available(long position) {
        return Math.max(0, this.downloaded - position);
    }

    @Override
    public void close() {
    }

}
