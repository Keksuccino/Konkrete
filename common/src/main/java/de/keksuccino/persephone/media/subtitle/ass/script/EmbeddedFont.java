package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.font.FontSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * A font in the {@code [Fonts]} section. Its data is text: every character has 6 bits, plus 33. It gets decoded when somebody reads it the first time, because nobody needs most of the fonts of a script. After that, only the decoded
 * data stays in the memory.
 */
final class EmbeddedFont implements FontSource {

    private final String name;
    /** All characters without line breaks, or NULL if they are decoded. */
    private byte @Nullable [] text;
    @Nullable
    private FontSource decoded;

    /**
     * @param text All characters of the data without line breaks.
     */
    EmbeddedFont(@NotNull String name, byte @NotNull [] text) {
        this.name = name;
        this.text = text;
    }

    @Override
    @NotNull
    public String getName() {
        return this.name;
    }

    @Override
    public long getSize() throws IOException {
        return this.getDecoded().getSize();
    }

    @Override
    public byte @NotNull [] read(long position, int length) throws IOException {
        return this.getDecoded().read(position, length);
    }

    private synchronized FontSource getDecoded() {
        if (this.decoded == null) {
            this.decoded = FontSource.of(this.name, decode(this.text));
            this.text = null;
        }
        return this.decoded;
    }

    /**
     * Four characters are three bytes. Two or three characters at the end are one or two bytes.
     *
     * @return Empty if one character is left at the end, because the data must be damaged then.
     */
    private static byte[] decode(byte[] text) {
        int rest = text.length % 4;
        if (rest == 1) return new byte[0];
        byte[] data = new byte[((text.length / 4) * 3) + Math.max(0, rest - 1)];
        int source = 0;
        int target = 0;
        for (int end = text.length - rest; source < end; source += 4) {
            int bits = (((text[source] - 33) & 63) << 18) | (((text[source + 1] - 33) & 63) << 12) | (((text[source + 2] - 33) & 63) << 6) | ((text[source + 3] - 33) & 63);
            data[target++] = (byte) (bits >> 16);
            data[target++] = (byte) (bits >> 8);
            data[target++] = (byte) bits;
        }
        if (rest > 0) {
            int bits = (((text[source] - 33) & 63) << 18) | (((text[source + 1] - 33) & 63) << 12) | ((rest == 3) ? (((text[source + 2] - 33) & 63) << 6) : 0);
            data[target++] = (byte) (bits >> 16);
            if (rest == 3) data[target] = (byte) (bits >> 8);
        }
        return data;
    }

}
