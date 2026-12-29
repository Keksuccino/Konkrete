package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

/**
 * A font that is completely in the memory.
 */
record MemoryFontSource(@NotNull String name, byte @NotNull [] data) implements FontSource {

    @Override
    @NotNull
    public String getName() {
        return this.name;
    }

    @Override
    public long getSize() {
        return this.data.length;
    }

    @Override
    public byte @NotNull [] read(long position, int length) throws IOException {
        if (position < 0L || length < 0 || position > this.data.length - length) throw new EOFException(this.name);
        // Reading everything needs no copy, because nobody changes the array
        if (length == this.data.length) return this.data;
        return Arrays.copyOfRange(this.data, (int) position, (int) position + length);
    }

}
