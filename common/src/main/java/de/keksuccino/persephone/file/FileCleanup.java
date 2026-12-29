package de.keksuccino.persephone.file;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps cache directories small by permanently deleting their oldest files.
 *
 * <p><b>Only use it for directories that have nothing but replaceable files in them.</b> It deletes every kind of file, also in all subdirectories,
 * and also the ones that users put there. Nothing goes to the trash.</p>
 *
 * <ul>
 *     <li>The age of a file is the time since its last modification. So caches that should keep often used files have to update the modification time
 *     ({@link Files#setLastModifiedTime}) when they use a file.</li>
 *     <li>Subdirectories that end up empty get deleted too. The directory itself always stays.</li>
 *     <li>Links to files only get deleted themselves, never the files they lead to. Linked subdirectories get left out.</li>
 *     <li>Files that can't get deleted, for example because they are in use, get skipped.</li>
 *     <li>Don't use it while something writes to the directory, because new files can't get created in a subdirectory that gets deleted at the same
 *     moment.</li>
 * </ul>
 */
public final class FileCleanup {

    private static final Logger LOGGER = LogManager.getLogger();

    private FileCleanup() {
    }

    /**
     * Permanently deletes all files in the directory and its subdirectories that are older than the given age, no matter what kind of files they are.
     * Does nothing if the directory doesn't exist.
     *
     * @param maxAge How long ago the last modification of a file can be.
     * @return How many files got deleted.
     */
    public static int deleteOlderThan(@NotNull Path directory, @NotNull Duration maxAge) throws IOException {
        Instant oldestAllowed = Instant.now().minus(maxAge);
        int deleted = 0;
        for (CachedFile file : listFiles(directory)) {
            if (file.lastModified().isBefore(oldestAllowed) && deleteFile(directory, file)) deleted++;
        }
        return deleted;
    }

    /**
     * Permanently deletes the oldest files in the directory and its subdirectories, no matter what kind of files they are, until all files together
     * aren't bigger than the given size anymore. The files that got modified the longest time ago go first. Does nothing if the directory doesn't
     * exist.
     *
     * @param maxBytes How many bytes all files can have together, including the ones in subdirectories.
     * @return How many files got deleted.
     */
    public static int trimToSize(@NotNull Path directory, long maxBytes) throws IOException {
        List<CachedFile> files = listFiles(directory);
        files.sort(Comparator.comparing(CachedFile::lastModified));
        long size = files.stream().mapToLong(CachedFile::size).sum();
        int deleted = 0;
        for (CachedFile file : files) {
            if (size <= maxBytes) break;
            if (!deleteFile(directory, file)) continue;
            size -= file.size();
            deleted++;
        }
        return deleted;
    }

    @NotNull
    private static List<CachedFile> listFiles(@NotNull Path directory) throws IOException {
        List<CachedFile> files = new ArrayList<>();
        for (Path path : FileFinder.findFiles(directory)) {
            try {
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                files.add(new CachedFile(path, attributes.lastModifiedTime().toInstant(), attributes.size()));
            } catch (IOException ex) {
                LOGGER.debug("[PERSEPHONE] Skipped a file that can't get read while cleaning up: {}", path, ex);
            }
        }
        return files;
    }

    private static boolean deleteFile(@NotNull Path directory, @NotNull CachedFile file) {
        try {
            Files.deleteIfExists(file.path());
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Skipped a file that can't get deleted while cleaning up: {}", file.path(), ex);
            return false;
        }
        try {
            Path parent = file.path().getParent();
            while (!parent.equals(directory) && FilePrimitives.deleteIfEmpty(parent)) {
                parent = parent.getParent();
            }
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Failed to delete an empty directory while cleaning up: {}", file.path().getParent(), ex);
        }
        return true;
    }

    private record CachedFile(@NotNull Path path, @NotNull Instant lastModified, long size) {
    }

}
