package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A font file on the disk. Opens the file for every read. That's cheap compared to the reads, which are few and large, nobody has to close anything, and nothing blocks the file on Windows.<br>
 * A {@link java.nio.channels.FileChannel} would be the wrong tool here: it fails as soon as the thread got interrupted, and then a font would count as broken for the rest of the game. Streams don't do that, and they also work for
 * files inside of a mod.
 */
record FileFontSource(@NotNull Path file) implements FontSource {

    @Override
    @NotNull
    public String getName() {
        return this.file.toString();
    }

    @Override
    public long getSize() throws IOException {
        return Files.size(this.file);
    }

    @Override
    public byte @NotNull [] read(long position, int length) throws IOException {
        if (position < 0L || length < 0) throw new EOFException(this.getName());
        byte[] data = new byte[length];
        try (InputStream stream = Files.newInputStream(this.file)) {
            // Only changes the position, without reading anything
            stream.skipNBytes(position);
            if (stream.readNBytes(data, 0, length) < length) throw new EOFException(this.getName());
        }
        return data;
    }

}
