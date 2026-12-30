package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.HashAlgorithm;
import de.keksuccino.persephone.file.TempPath;
import de.keksuccino.persephone.util.CloseableUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The part of a download that is there already. Sits next to the target file until the download is complete.
 *
 * <p>If it should survive restarts, its name has a hash of the URL, to find it again, and a hash of the version of the file on the server, to never put parts of two different versions together.
 * That way, it doesn't need a second file with information that could get out of sync.</p>
 */
final class PartialFile implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Files with this prefix and suffix count as temporary files, so all file operations and directory watchers of Persephone ignore them. */
    private static final String PREFIX = ".persephone-download-";
    private static final String SUFFIX = ".tmp";
    private static final int HASH_LENGTH = 16;
    /** After this time, nobody is going to continue a download anymore. Signed URLs change every time, so their files would stay forever otherwise. */
    private static final Duration MAX_AGE = Duration.ofDays(14L);

    private final Path directory;
    /** NULL if nothing of the download should survive. */
    @Nullable
    private final PartialFileLock lock;
    private final String namePrefix;
    @Nullable
    private Path file;
    /** Only for files that shouldn't survive. */
    @Nullable
    private TempPath tempPath;
    /** The version of the file on the server that the existing data belongs to, or NULL if it isn't known. */
    @Nullable
    private String versionHash;

    private PartialFile(@NotNull Path directory, @Nullable PartialFileLock lock, @NotNull String namePrefix) {
        this.directory = directory;
        this.lock = lock;
        this.namePrefix = namePrefix;
    }

    /**
     * @param directory The directory of the target file. Has to exist.
     * @param url The complete URL with all query parameters.
     * @param keep If the file should survive when the download fails, to continue it later. Ignored if another download uses that file right now.
     */
    @NotNull
    static PartialFile open(@NotNull Path directory, @NotNull String url, boolean keep) throws IOException {
        String name = PREFIX + hash(url);
        PartialFileLock lock = keep ? PartialFileLock.tryAcquire(directory.toRealPath().resolve(name + SUFFIX)) : null;
        PartialFile partialFile = new PartialFile(directory, lock, ((lock != null) ? name : (PREFIX + UUID.randomUUID())) + "-");
        try {
            partialFile.findExistingFiles();
            return partialFile;
        } catch (IOException | RuntimeException ex) {
            partialFile.close();
            throw ex;
        }
    }

    private void findExistingFiles() throws IOException {
        Instant oldestAllowed = Instant.now().minus(MAX_AGE);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.directory, path -> path.getFileName().toString().startsWith(PREFIX) && path.getFileName().toString().endsWith(SUFFIX))) {
            for (Path existingFile : files) {
                String name = existingFile.getFileName().toString();
                if (!name.startsWith(this.namePrefix)) {
                    // Files that get downloaded right now change all the time, so they never are that old
                    if (isOlderThan(existingFile, oldestAllowed)) FileUtils.deleteQuietly(existingFile);
                    continue;
                }
                // Normally, there is only one
                if (this.file != null) FileUtils.deleteQuietly(this.file);
                this.file = existingFile;
                this.versionHash = name.substring(this.namePrefix.length(), name.length() - SUFFIX.length());
            }
        }
    }

    private static boolean isOlderThan(@NotNull Path file, @NotNull Instant time) {
        try {
            return Files.getLastModifiedTime(file).toInstant().isBefore(time);
        } catch (IOException ex) {
            // Another download deleted or moved it
            return false;
        }
    }

    /**
     * Deletes everything that is left of a download that didn't get continued.
     */
    static void deleteLeftovers(@NotNull Path directory, @NotNull String url) {
        try (PartialFile partialFile = open(directory, url, true)) {
            partialFile.delete();
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to delete an incomplete download in: {}", directory, ex);
        }
    }

    /**
     * @return How many bytes are there already that could get used to continue the download.
     */
    long getSize() throws IOException {
        return ((this.file != null) && (this.versionHash != null) && Files.exists(this.file)) ? Files.size(this.file) : 0L;
    }

    /**
     * @param version Identifies the version of the file on the server, or NULL if the server doesn't tell anything that could do that.
     * @return If the existing data is the start of that version.
     */
    boolean belongsTo(@Nullable String version) {
        return (version != null) && hash(version).equals(this.versionHash);
    }

    /**
     * Deletes the existing data and starts with an empty file.
     *
     * @see #belongsTo(String)
     */
    void restart(@Nullable String version) throws IOException {
        this.delete();
        this.versionHash = (version != null) ? hash(version) : null;
        this.file = this.directory.resolve(this.namePrefix + ((this.versionHash != null) ? this.versionHash : "") + SUFFIX);
        // Without knowing the version, nobody could ever continue the download later
        if ((this.lock == null) || (this.versionHash == null)) this.tempPath = TempPath.of(this.file);
    }

    /**
     * @param position Where to continue. Everything after it gets removed.
     */
    @NotNull
    Writer openWriter(long position) throws IOException {
        FileChannel channel = FileChannel.open(this.getFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            channel.truncate(position).position(position);
            return new Writer(channel);
        } catch (IOException | RuntimeException ex) {
            CloseableUtils.closeAfterProblem(channel, ex);
            throw ex;
        }
    }

    @NotNull
    Path getFile() {
        if (this.file == null) throw new IllegalStateException("The download didn't start yet");
        return this.file;
    }

    void delete() throws IOException {
        if (this.file != null) FileUtils.delete(this.file);
        if (this.tempPath != null) this.tempPath.close();
        this.tempPath = null;
        this.file = null;
        this.versionHash = null;
    }

    @Override
    public void close() {
        if (this.tempPath != null) this.tempPath.close();
        if (this.lock != null) this.lock.close();
    }

    @NotNull
    private static String hash(@NotNull String text) {
        return HashAlgorithm.SHA_256.hashText(text).substring(0, HASH_LENGTH);
    }

    static final class Writer implements AutoCloseable {

        private final FileChannel channel;
        private final OutputStream out;

        private Writer(@NotNull FileChannel channel) {
            this.channel = channel;
            this.out = Channels.newOutputStream(channel);
        }

        void write(byte @NotNull [] buffer, int length) throws IOException {
            this.out.write(buffer, 0, length);
        }

        /**
         * Waits until everything really is on the drive, so a power loss can't leave a file behind that looks complete but isn't.
         */
        void flushToDrive() throws IOException {
            this.channel.force(true);
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }

    }

}
