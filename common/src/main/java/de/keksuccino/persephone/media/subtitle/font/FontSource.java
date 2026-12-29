package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Path;

/**
 * A font file that gets read piece by piece, because most fonts of a system or a video never get used, and the used ones only need a few of their glyphs.
 */
public interface FontSource {

    /**
     * Name of the file, for messages.
     */
    @NotNull
    String getName();

    long getSize() throws IOException;

    /**
     * Reads bytes at any position.
     *
     * @throws IOException Also if the file ends before.
     */
    byte @NotNull [] read(long position, int length) throws IOException;

    /**
     * A file on the disk. It's only open while something gets read from it.
     */
    @NotNull
    static FontSource of(@NotNull Path file) {
        return new FileFontSource(file);
    }

    /**
     * A font in the memory. The array must not change anymore.
     */
    @NotNull
    static FontSource of(@NotNull String name, byte @NotNull [] data) {
        return new MemoryFontSource(name, data);
    }

}
