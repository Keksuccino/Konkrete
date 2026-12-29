package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import org.jetbrains.annotations.NotNull;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.SoftReference;

/**
 * A WOFF2 file that looks like a normal font file to everybody else. All tables are compressed together there, even the names, so reading anything needs the complete file. The unpacked data stays in the memory as long as there is
 * enough of it, or until {@link #release()}. If something needs it later, it gets unpacked again.
 */
final class Woff2FontSource implements FontSource {

    /** Fonts that come with videos are untrusted, and a few kilobytes can become gigabytes. */
    private static final int MAX_SIZE = 64 * 1024 * 1024;

    private final FontSource file;
    private SoftReference<byte[]> data = new SoftReference<>(null);

    Woff2FontSource(@NotNull FontSource file) {
        this.file = file;
    }

    @Override
    @NotNull
    public String getName() {
        return this.file.getName();
    }

    @Override
    public long getSize() throws IOException {
        return this.unpack().length;
    }

    @Override
    public byte @NotNull [] read(long position, int length) throws IOException {
        return FontSource.of(this.getName(), this.unpack()).read(position, length);
    }

    /**
     * Frees the unpacked data. Videos can come with many fonts and only use a few of them, so nothing but their names should stay in the memory.
     */
    synchronized void release() {
        this.data.clear();
    }

    private synchronized byte @NotNull [] unpack() throws IOException {
        byte[] data = this.data.get();
        if (data == null) {
            long size = this.file.getSize();
            if (size > MAX_SIZE) throw new IOException("The font is too large");
            data = Woff2Reader.unpack(new ByteArrayInputStream(this.file.read(0L, (int) size)), MAX_SIZE);
            this.data = new SoftReference<>(data);
        }
        return data;
    }

}
