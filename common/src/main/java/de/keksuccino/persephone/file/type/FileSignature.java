package de.keksuccino.persephone.file.type;

import org.jetbrains.annotations.NotNull;
import java.nio.charset.StandardCharsets;

/**
 * Recognizes a file format by the first bytes of a file, because most formats always start with the same ones.
 *
 * <pre>{@code
 * FileSignature webp = FileSignature.text(0, "RIFF").and(FileSignature.text(8, "WEBP"));
 * }</pre>
 */
@FunctionalInterface
public interface FileSignature {

    /** How many bytes of a file get checked. */
    int MAX_BYTES = 16 * 1024;

    /**
     * @param start The first {@link #MAX_BYTES} bytes of the file, or the whole file if it is shorter than that. Must not get changed.
     */
    boolean matches(byte @NotNull [] start);

    /**
     * @param offset Where in the file the bytes are.
     * @param bytes The expected bytes, from 0 to 255.
     */
    @NotNull
    static FileSignature bytes(int offset, int... bytes) {
        byte[] expected = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            expected[i] = (byte) bytes[i];
        }
        return start -> hasBytes(start, offset, expected);
    }

    /**
     * Like {@link #bytes(int, int...)}, but for formats that have ASCII text at the start.
     */
    @NotNull
    static FileSignature text(int offset, @NotNull String text) {
        byte[] expected = text.getBytes(StandardCharsets.US_ASCII);
        return start -> hasBytes(start, offset, expected);
    }

    @NotNull
    default FileSignature and(@NotNull FileSignature other) {
        return start -> this.matches(start) && other.matches(start);
    }

    @NotNull
    default FileSignature or(@NotNull FileSignature other) {
        return start -> this.matches(start) || other.matches(start);
    }

    @NotNull
    default FileSignature andNot(@NotNull FileSignature other) {
        return start -> this.matches(start) && !other.matches(start);
    }

    private static boolean hasBytes(byte @NotNull [] start, int offset, byte @NotNull [] expected) {
        if ((start.length - offset) < expected.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (start[offset + i] != expected[i]) return false;
        }
        return true;
    }

}
