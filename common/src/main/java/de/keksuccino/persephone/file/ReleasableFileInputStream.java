package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;

/**
 * A stream of a file that any thread can close, also while another thread reads from it, for example when a texture gets closed in the main thread while its loading thread still
 * reads the file. Closing waits for a read that runs right now, so once {@link #close()} returns, the file isn't open anymore and doesn't block programs on Windows from changing
 * it. All reads after that fail with an {@link IOException}.
 *
 * <p>Has no buffer, so reading single bytes or numbers from it is very slow. Put a {@link java.io.BufferedInputStream} around it for that. Other threads can still close this
 * stream then.</p>
 *
 * <p>Works for one reading thread at a time, like every stream. Interrupting that thread does nothing to the stream.</p>
 */
public final class ReleasableFileInputStream extends InputStream {

    /** A single read never reads more than this, so closing never waits long for it. */
    static final int MAX_READ_BYTES = 64 * 1024;

    /**
     * Reads and closing have to take turns. If a file gets closed in the middle of a read, the system can give its number to the next file that gets opened, and the read would continue
     * in that other file.
     */
    private final Object lock = new Object();
    private final FileInputStream in;
    /** Guarded by the lock. */
    private boolean closed;

    /**
     * @param file Has to be a file on the drive, not one inside of a ZIP file.
     */
    public ReleasableFileInputStream(@NotNull Path file) throws FileNotFoundException {
        this.in = new FileInputStream(file.toFile());
    }

    @Override
    public int read() throws IOException {
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return this.in.read();
        }
    }

    @Override
    public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (length == 0) return 0;
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return this.in.read(buffer, offset, Math.min(length, MAX_READ_BYTES));
        }
    }

    @Override
    public long skip(long count) throws IOException {
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return this.in.skip(count);
        }
    }

    @Override
    public int available() throws IOException {
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return this.in.available();
        }
    }

    /**
     * Can get called from any thread and more than once.
     */
    @Override
    public void close() throws IOException {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.in.close();
        }
    }

    private void ensureOpenLocked() throws IOException {
        if (this.closed) throw new IOException("The stream got closed");
    }

}
