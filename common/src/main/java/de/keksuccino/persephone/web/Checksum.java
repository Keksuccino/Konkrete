package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.HashAlgorithm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The hash a file should have. Shows if a file is complete and if nobody changed it.
 *
 * <p>MD5 and SHA-1 only find broken files. To find files that somebody manipulated, it has to be a SHA-256 or SHA-512 hash from a trusted place, like the code of the mod. A hash from the same
 * server as the file doesn't help against that, because whoever can change the file there can change the hash too.</p>
 *
 * @param hash A hex string in lower case.
 */
public record Checksum(@NotNull HashAlgorithm algorithm, @NotNull String hash) {

    private static final Pattern HEX = Pattern.compile("(?i)[0-9a-f]+");
    /** Like {@code sha256:0123abcd...}, which is what GitHub uses. */
    private static final Pattern PREFIXED_LINE = Pattern.compile("(?i)(?:md5|sha-?(?:1|256|512)):([0-9a-f]+)");
    /** Like {@code 0123abcd...  file.zip}, which is what the {@code sha256sum} program writes. Only has a hash if the file is for one single file. */
    private static final Pattern NORMAL_LINE = Pattern.compile("(?i)\\\\?([0-9a-f]+)(?:\\s+\\*?(.+))?");
    /** Like {@code SHA256 (file.zip) = 0123abcd...}, which is what some programs on macOS and BSD systems write. */
    private static final Pattern BSD_LINE = Pattern.compile("(?i)[a-z0-9-]+\\s*\\((.+)\\)\\s*=\\s*([0-9a-f]+)");

    public Checksum {
        hash = hash.toLowerCase(Locale.ROOT);
        if (algorithm != getAlgorithm(hash)) throw new IllegalArgumentException("Not a valid " + algorithm + " hash: " + hash);
    }

    /**
     * @param hash An MD5, SHA-1, SHA-256 or SHA-512 hash as hex string, in upper or lower case.
     * @throws IllegalArgumentException If this isn't such a hash.
     */
    @NotNull
    public static Checksum of(@NotNull String hash) {
        HashAlgorithm algorithm = getAlgorithm(hash.strip());
        if (algorithm == null) throw new IllegalArgumentException("Not a valid hash: " + hash);
        return new Checksum(algorithm, hash.strip());
    }

    /**
     * Reads checksum files, like the {@code .sha256} and {@code SHA256SUMS} files many projects offer next to their downloads.
     *
     * @param text The content of the checksum file, which can have the hashes of multiple files.
     * @param fileName The name of the file to get the checksum for. Doesn't matter if there is only one hash.
     * @throws IOException If there is no hash for this file.
     */
    @NotNull
    public static Checksum parse(@NotNull String text, @NotNull String fileName) throws IOException {
        Checksum onlyChecksum = null;
        int count = 0;
        for (String line : text.lines().map(String::strip).toList()) {
            Matcher matcher;
            String hash;
            String name = null;
            if ((matcher = PREFIXED_LINE.matcher(line)).matches()) {
                hash = matcher.group(1);
            } else if ((matcher = BSD_LINE.matcher(line)).matches()) {
                name = matcher.group(1);
                hash = matcher.group(2);
            } else if ((matcher = NORMAL_LINE.matcher(line)).matches()) {
                hash = matcher.group(1);
                name = matcher.group(2);
            } else {
                continue;
            }
            HashAlgorithm algorithm = getAlgorithm(hash);
            if (algorithm == null) continue;
            Checksum checksum = new Checksum(algorithm, hash);
            // The names can have paths
            if ((name != null) && name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).equals(fileName)) return checksum;
            onlyChecksum = checksum;
            count++;
        }
        if (count != 1) throw new IOException("The checksum file has no hash for: " + fileName);
        return onlyChecksum;
    }

    /**
     * Checks if the file has this hash. Reads the whole file, so never do this with big files in the main thread.
     *
     * @throws IOException If the file doesn't exist or can't get read.
     */
    public boolean matches(@NotNull Path file) throws IOException {
        return this.algorithm.matches(file, this.hash);
    }

    /**
     * @param operation Can stop this, because reading big files takes long.
     */
    boolean matches(@NotNull Path file, @NotNull WebOperation operation) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return this.algorithm.hash(operation.watch(in)).equals(this.hash);
        }
    }

    @Nullable
    private static HashAlgorithm getAlgorithm(@NotNull String hash) {
        if (!HEX.matcher(hash).matches()) return null;
        return switch (hash.length()) {
            case 32 -> HashAlgorithm.MD5;
            case 40 -> HashAlgorithm.SHA_1;
            case 64 -> HashAlgorithm.SHA_256;
            case 128 -> HashAlgorithm.SHA_512;
            default -> null;
        };
    }

}
