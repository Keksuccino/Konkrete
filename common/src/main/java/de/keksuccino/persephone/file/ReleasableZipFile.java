package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * A ZIP file that stays open, for reading files out of it over time. Every thread can read from it and close it, also while others still read, for example when an animation gets closed in the main
 * thread while another thread still loads its next frame.
 *
 * <pre>{@code
 * ReleasableZipFile zip = ReleasableZipFile.open(file);
 * ZipEntry entry = zip.getEntry("frames/1.png");
 * byte[] frame = zip.readEntry(entry, 16L * 1024L * 1024L);
 * }</pre>
 *
 * <p>Closing waits for a read that runs right now, so once {@link #close()} returns, the file isn't open anymore and doesn't block programs on Windows from changing it. All reads after that fail
 * with an {@link IOException}. Java's own {@link ZipFile} throws a {@link NullPointerException} in that case.</p>
 */
public final class ReleasableZipFile implements AutoCloseable {

    /** A single read never unpacks more than this, so closing never waits long for it. */
    static final int MAX_LOCKED_READ_BYTES = 64 * 1024;
    /** ZIP files can claim any size for the files in them, so only files up to this size get an array for their whole content before anything got read. */
    private static final long MAX_TRUSTED_ENTRY_BYTES = 64L * 1024L * 1024L;

    private final Object lock = new Object();
    private final ZipFile zipFile;
    /** Guarded by the lock. */
    private boolean closed;

    private ReleasableZipFile(@NotNull ZipFile zipFile) {
        this.zipFile = zipFile;
    }

    /**
     * @throws ZipException If the file is damaged or no ZIP file.
     */
    @NotNull
    public static ReleasableZipFile open(@NotNull Path file) throws IOException {
        return new ReleasableZipFile(ZipUtils.open(file));
    }

    /**
     * @return A mutable list with all files and directories in the ZIP file. Doesn't read from the drive, that happened when the ZIP file got opened.
     */
    @NotNull
    public List<ZipEntry> getEntries() throws IOException {
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return new ArrayList<>(Collections.list(this.zipFile.entries()));
        }
    }

    /**
     * @param name The full path in the ZIP file, like {@code textures/image.png}.
     * @return NULL if there is no such file.
     */
    @Nullable
    public ZipEntry getEntry(@NotNull String name) throws IOException {
        synchronized (this.lock) {
            this.ensureOpenLocked();
            return this.zipFile.getEntry(name);
        }
    }

    /**
     * Unpacks a whole file into the memory.
     *
     * @param maxBytes How many bytes the unpacked file can have. Small ZIP files can have gigantic content, so always set a limit for files from untrusted sources.
     * @throws IOException If the ZIP file got closed, the file in it is damaged, or the unpacked file has more bytes than allowed.
     */
    public byte @NotNull [] readEntry(@NotNull ZipEntry entry, long maxBytes) throws IOException {
        long size = entry.getSize();
        if (size > maxBytes) throw new IOException("The file in the ZIP file has " + FileUtils.formatSize(size) + ", but only " + FileUtils.formatSize(maxBytes) + " are allowed: " + entry.getName());
        try (InputStream in = this.openEntry(entry)) {
            if ((size < 0L) || (size > MAX_TRUSTED_ENTRY_BYTES)) return FileUtils.readBytes(in, maxBytes);
            byte[] bytes = new byte[(int) size];
            in.readNBytes(bytes, 0, bytes.length);
            // The stream only notices damaged content once it reaches the end
            if (in.read() != -1) throw new ZipException("A file in the ZIP file is bigger than the ZIP file says: " + entry.getName());
            return bytes;
        }
    }

    /**
     * Only unpacks the start of a file, for example to look at its header. Doesn't notice if the file is damaged.
     *
     * @param target Gets filled until it is full or the file ends.
     * @return How many bytes got read.
     */
    public int readEntryStart(@NotNull ZipEntry entry, byte @NotNull [] target) throws IOException {
        try (InputStream in = this.openEntry(entry)) {
            return in.readNBytes(target, 0, target.length);
        }
    }

    /**
     * Opens a file in the ZIP file, to unpack it while reading. Closing the ZIP file also closes the stream.
     *
     * @return Fails at the end if the file is damaged. Has to get closed.
     */
    @NotNull
    public InputStream openEntry(@NotNull ZipEntry entry) throws IOException {
        InputStream in;
        synchronized (this.lock) {
            this.ensureOpenLocked();
            in = this.zipFile.getInputStream(entry);
        }
        if (in == null) throw new IOException("There is no such file in the ZIP file: " + entry.getName());
        return new ZipUtils.EntryInputStream(new LockedInputStream(in), entry, new ZipUtils.SizeLimit(Long.MAX_VALUE));
    }

    /**
     * Can get called from any thread and more than once.
     */
    @Override
    public void close() throws IOException {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.zipFile.close();
        }
    }

    private void ensureOpenLocked() throws IOException {
        if (this.closed) throw new IOException("The ZIP file got closed");
    }

    /**
     * Makes reads take turns with closing the ZIP file. Without that, the ZIP file could throw away the unpacker while a read still uses it.
     */
    private final class LockedInputStream extends FilterInputStream {

        private LockedInputStream(@NotNull InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            synchronized (ReleasableZipFile.this.lock) {
                ReleasableZipFile.this.ensureOpenLocked();
                return super.read();
            }
        }

        @Override
        public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, buffer.length);
            synchronized (ReleasableZipFile.this.lock) {
                ReleasableZipFile.this.ensureOpenLocked();
                return super.read(buffer, offset, Math.min(length, MAX_LOCKED_READ_BYTES));
            }
        }

        @Override
        public int available() throws IOException {
            synchronized (ReleasableZipFile.this.lock) {
                ReleasableZipFile.this.ensureOpenLocked();
                return super.available();
            }
        }

        @Override
        public void close() throws IOException {
            synchronized (ReleasableZipFile.this.lock) {
                super.close();
            }
        }

    }

}
