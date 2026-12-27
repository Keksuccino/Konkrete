package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Hashes files, data and text. All hashes are lower case hex strings.<br>
 * {@link #MD5} and {@link #SHA_1} are only good for spotting changes and for services that still use them. Use {@link #SHA_256} or
 * {@link #SHA_512} to check that nobody tampered with a file.
 */
public enum HashAlgorithm {

    MD5("MD5"),
    SHA_1("SHA-1"),
    SHA_256("SHA-256"),
    SHA_512("SHA-512");

    private final String algorithmName;

    HashAlgorithm(@NotNull String algorithmName) {
        this.algorithmName = algorithmName;
    }

    @NotNull
    public String hash(@NotNull Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return this.hash(in);
        }
    }

    /**
     * Hashes everything that is left in the stream. The caller has to close the stream.
     */
    @NotNull
    public String hash(@NotNull InputStream in) throws IOException {
        MessageDigest digest = this.createDigest();
        byte[] buffer = new byte[FileUtils.BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    @NotNull
    public String hash(byte @NotNull [] data) {
        return HexFormat.of().formatHex(this.createDigest().digest(data));
    }

    /**
     * Hashes the text itself as UTF-8. Doesn't read a file, even if the text is a path.
     */
    @NotNull
    public String hashText(@NotNull String text) {
        return this.hash(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @param expectedHash The expected hash as hex string, in upper or lower case.
     */
    public boolean matches(@NotNull Path file, @NotNull String expectedHash) throws IOException {
        return this.hash(file).equalsIgnoreCase(expectedHash.trim());
    }

    @NotNull
    private MessageDigest createDigest() {
        try {
            return MessageDigest.getInstance(this.algorithmName);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Java is missing the hash algorithm " + this.algorithmName, ex);
        }
    }

}
