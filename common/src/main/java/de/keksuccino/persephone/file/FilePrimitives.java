package de.keksuccino.persephone.file;

import org.apache.commons.lang3.SystemUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The basic steps that all file operations of this package are built from. They take care of links, locks, conflicts and crashes in one single place.
 */
final class FilePrimitives {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String TEMP_PREFIX = ".persephone-";
    private static final String TEMP_SUFFIX = ".tmp";
    private static final int MAX_LINK_DEPTH = 40;
    /** Windows doesn't let anyone replace or delete files that are open, and virus scanners open new files for a moment. Other systems have no such locks. */
    private static final long[] LOCK_RETRY_DELAYS_MS = SystemUtils.IS_OS_WINDOWS ? new long[] {10L, 20L, 40L, 80L, 160L} : new long[0];
    /** Guards the final step of {@link #settle(Path, Path, FileConflictStrategy)}. Only gets held for the time of a rename. */
    private static final Object SETTLE_LOCK = new Object();

    private FilePrimitives() {
    }

    // ---------------------------------------- Changing files ----------------------------------------

    /**
     * Creates something at a temporary path next to the target, and only moves it to the target once it is complete. If anything fails, the temporary path gets deleted and the target stays as it was.
     * The parent directory of the target has to exist.
     *
     * @param creator Creates the file or directory at the temporary path it gets.
     * @return Where it ended up, or NULL if it got skipped because of a conflict.
     */
    @Nullable
    static Path place(@NotNull Path target, @NotNull FileConflictStrategy conflicts, @NotNull PathOperation creator) throws IOException {
        Path tempPath = createTempPath(target);
        try {
            creator.run(tempPath);
            Path placed = settle(tempPath, target, conflicts);
            if (placed == null) FileUtils.delete(tempPath);
            return placed;
        } catch (Throwable ex) {
            try {
                FileUtils.delete(tempPath);
            } catch (IOException | RuntimeException cleanupEx) {
                ex.addSuppressed(cleanupEx);
            }
            throw ex;
        }
    }

    /**
     * Moves a file, link or complete directory to a target on the same drive, and solves conflicts in the same step. The parent directory of the target has to exist.
     *
     * <p>Systems can't check if a path is free and move something there in one step. So without the lock, two threads could choose the same free path, and one of them would replace the file of the
     * other one. That's why conflicts have to get solved here, even if they got checked before.</p>
     *
     * @return Where it ended up, or NULL if it got skipped because of a conflict.
     * @throws AtomicMoveNotSupportedException If the target is on another drive. Nothing has changed then.
     * @throws FileAlreadyExistsException If both are directories, no matter which strategy, because this never merges them. The caller has to do that. Also if a file would replace a directory, and
     *                                    for every conflict with {@link FileConflictStrategy#FAIL}.
     */
    @Nullable
    static Path settle(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts) throws IOException {
        BasicFileAttributes attributes = readAttributes(source);
        boolean directory = isRealDirectory(source, attributes);
        boolean link = isLink(source, attributes);
        List<Path> replacedEntries = new ArrayList<>(1);
        Path settled = retryIfLocked(() -> {
            synchronized (SETTLE_LOCK) {
                Path freeTarget = resolveConflict(target, directory, link, conflicts);
                if (freeTarget == null) return null;
                if (!Files.exists(freeTarget, LinkOption.NOFOLLOW_LINKS)) {
                    Files.move(source, freeTarget, StandardCopyOption.ATOMIC_MOVE);
                } else if (directory && Files.isDirectory(freeTarget)) {
                    throw new FileAlreadyExistsException(freeTarget.toString());
                } else if (directory || link || isLink(freeTarget, readAttributes(freeTarget))) {
                    replacedEntries.add(swap(source, freeTarget));
                } else {
                    replaceFile(source, freeTarget);
                }
                return freeTarget;
            }
        });
        // Deleting can take a moment if another program uses the file, so this must not happen while holding the lock
        replacedEntries.forEach(FileUtils::deleteQuietly);
        return settled;
    }

    /**
     * Replaces a file with another one in one single step, so the target never is missing or incomplete.
     */
    private static void replaceFile(@NotNull Path source, @NotNull Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AccessDeniedException ex) {
            if (!clearReadOnly(target)) throw ex;
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        }
    }

    /**
     * Replaces a file or link in all cases where the system can't do that in one step. If anything fails, the target stays as it was.
     *
     * @return Where the replaced file or link is now. The caller has to delete it.
     */
    @NotNull
    private static Path swap(@NotNull Path source, @NotNull Path target) throws IOException {
        Path oldEntry = createTempPath(target);
        Files.move(target, oldEntry, StandardCopyOption.ATOMIC_MOVE);
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException ex) {
            try {
                Files.move(oldEntry, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | RuntimeException restoreEx) {
                LOGGER.error("[PERSEPHONE] Failed to restore a file after replacing it failed. It still exists at: {}", oldEntry, restoreEx);
                ex.addSuppressed(restoreEx);
            }
            throw ex;
        }
        return oldEntry;
    }

    /**
     * Only tells how a conflict would get solved and changes nothing. Good for skipping expensive work early, but only {@link #settle(Path, Path, FileConflictStrategy)}
     * can really solve conflicts.
     *
     * @param directory If the source is a directory. Directories get merged, so existing directories are no conflict for them.
     * @param link If the source is a link.
     * @return The path to use instead of the target, or NULL if the source should get skipped.
     */
    @Nullable
    static Path resolveConflict(@NotNull Path target, boolean directory, boolean link, @NotNull FileConflictStrategy conflicts) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return target;
        // Links can replace links to directories, but files can't, because that would cut off everything the directory has in it
        boolean targetIsDirectory = link ? isRealDirectory(target, readAttributes(target)) : Files.isDirectory(target);
        if (directory && targetIsDirectory) return target;
        return switch (conflicts) {
            case OVERWRITE -> {
                // Most likely someone passed the directory a file should end up in, instead of the full path. Never delete a whole directory for that.
                if (targetIsDirectory) throw new FileAlreadyExistsException(target.toString(), null, "Can't replace a directory with a file");
                yield target;
            }
            case SKIP -> null;
            case RENAME -> directory ? FileUtils.findAvailableDirectory(target) : FileUtils.findAvailableFile(target);
            case FAIL -> throw new FileAlreadyExistsException(target.toString());
        };
    }

    /**
     * Renames something without looking for conflicts, so the target has to be free.
     *
     * @throws AtomicMoveNotSupportedException If the target is on another drive. Nothing has changed then.
     */
    static void rename(@NotNull Path source, @NotNull Path target) throws IOException {
        retryIfLocked(() -> Files.move(source, target, StandardCopyOption.ATOMIC_MOVE));
    }

    /**
     * Deletes a file, a link or an empty directory, if it exists. Also deletes read-only files.
     *
     * @throws DirectoryNotEmptyException If something is in the directory.
     */
    static void deleteSingle(@NotNull Path path) throws IOException {
        retryIfLocked(() -> {
            try {
                return Files.deleteIfExists(path);
            } catch (AccessDeniedException ex) {
                if (!clearReadOnly(path)) throw ex;
                return Files.deleteIfExists(path);
            }
        });
    }

    /**
     * @return FALSE if the directory stays, because something is in it.
     */
    static boolean deleteIfEmpty(@NotNull Path directory) throws IOException {
        try {
            deleteSingle(directory);
            return true;
        } catch (DirectoryNotEmptyException ex) {
            return false;
        }
    }

    /**
     * Permanently deletes a complete directory or file, but gives it a temporary name first. So if deleting stops halfway, nobody can mistake what is left for something complete.
     * Only logs failures. If the rename fails, everything stays as it is.
     */
    static void discardQuietly(@NotNull Path path) {
        Path tempPath = createTempPath(path);
        try {
            rename(path, tempPath);
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to delete: {}", path, ex);
            return;
        }
        FileUtils.deleteQuietly(tempPath);
    }

    /**
     * Read-only files can't get deleted or replaced on Windows. On all other systems, that only depends on the directory they are in.
     *
     * @return If the file was read-only and isn't anymore, so it makes sense to try again.
     */
    private static boolean clearReadOnly(@NotNull Path path) {
        DosFileAttributeView view = SystemUtils.IS_OS_WINDOWS ? Files.getFileAttributeView(path, DosFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) : null;
        if (view == null) return false;
        try {
            if (!view.readAttributes().isReadOnly()) return false;
            view.setReadOnly(false);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * Creates an empty file that never has more permissions than the template, so nobody can read private content while it gets written. Its owner can always read and write it.
     *
     * @param template Doesn't have to exist.
     */
    static void createFileLike(@NotNull Path template, @NotNull Path file) throws IOException {
        if (supportsPosixPermissions(template) && Files.exists(template)) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(template);
            permissions.add(PosixFilePermission.OWNER_READ);
            permissions.add(PosixFilePermission.OWNER_WRITE);
            Files.createFile(file, PosixFilePermissions.asFileAttribute(permissions));
        } else {
            Files.createFile(file);
        }
    }

    /**
     * Creates an empty directory that never has more permissions than the template, so nobody can look into a private directory while it gets filled. Its owner can always read and write it. Once it
     * is complete, the caller has to copy the real permissions with {@link #copyPermissionsQuietly(Path, Path)}.
     *
     * @param template Has to exist, unlike the one of {@link #createFileLike(Path, Path)}.
     */
    static void createDirectoryLike(@NotNull Path template, @NotNull Path directory) throws IOException {
        if (supportsPosixPermissions(template)) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(template);
            permissions.addAll(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
            Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(permissions));
        } else {
            FileUtils.createDirectory(directory);
        }
    }

    /**
     * Waits until the content of the file really is on the drive. Also works if the thread is interrupted, which normally closes channels.
     */
    static void flushToDrive(@NotNull Path file) throws IOException {
        boolean interrupted = false;
        try {
            while (true) {
                interrupted |= Thread.interrupted();
                // FileDescriptor.sync() would be simpler, but on macOS it returns before the drive has written anything
                try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
                    channel.force(true);
                    return;
                } catch (ClosedByInterruptException ex) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------- Locks ----------------------------------------

    /**
     * Runs the operation again after a short break if another program keeps the file open. Only does that on Windows, and gives up after about 300 milliseconds.
     */
    static <T> T retryIfLocked(@NotNull FileOperation<T> operation) throws IOException {
        return retryIfLocked(operation, LOCK_RETRY_DELAYS_MS);
    }

    static <T> T retryIfLocked(@NotNull FileOperation<T> operation, long @NotNull [] retryDelaysMs) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                return operation.run();
            } catch (FileSystemException ex) {
                // Everything that can't be caused by a lock has its own exception type, like a missing file
                boolean maybeLocked = (ex.getClass() == FileSystemException.class) || (ex instanceof AccessDeniedException);
                if (!maybeLocked || (attempt >= retryDelaysMs.length)) throw ex;
                try {
                    Thread.sleep(retryDelaysMs[attempt]);
                } catch (InterruptedException interruptedEx) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }

    // ---------------------------------------- Temporary paths ----------------------------------------

    /**
     * @return A free path next to the target, so on the same drive.
     */
    @NotNull
    static Path createTempPath(@NotNull Path target) {
        return target.resolveSibling(TEMP_PREFIX + Long.toHexString(ThreadLocalRandom.current().nextLong()) + TEMP_SUFFIX);
    }

    /**
     * @return If the path is one of the temporary paths that only exist while the target next to them gets created.
     */
    static boolean isTempPath(@NotNull Path path) {
        String name = PathUtils.getFileName(path);
        return name.startsWith(TEMP_PREFIX) && name.endsWith(TEMP_SUFFIX);
    }

    // ---------------------------------------- Links and attributes ----------------------------------------

    /**
     * Never follows links, so links have their own attributes.
     */
    @NotNull
    static BasicFileAttributes readAttributes(@NotNull Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Junctions are links to directories that only exist on Windows. Java doesn't see them as symbolic links but as "other" files. Up to Java 25, they also count as directories
     * and Java goes into them like into normal ones, so everything that walks through directories has to check for them.<br>
     * All files and directories that are managed by a cloud storage like OneDrive count as "other" files as well. Only the real path tells them apart.
     */
    static boolean isJunction(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
        if (!attributes.isOther()) return false;
        try {
            Path parent = path.toAbsolutePath().normalize().getParent();
            return (parent == null) || !path.toRealPath().equals(parent.toRealPath().resolve(PathUtils.getFileName(path)));
        } catch (IOException ex) {
            // Most likely a broken junction. Everything handles links with more care than directories, so that is the safer choice.
            return true;
        }
    }

    static boolean isLink(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
        return attributes.isSymbolicLink() || isJunction(path, attributes);
    }

    /**
     * @return If this is a directory and no link to one.
     */
    static boolean isRealDirectory(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
        // Newer Java versions don't see directories of a cloud storage as directories anymore, but the old file API still does
        boolean directory = attributes.isDirectory() || (SystemUtils.IS_OS_WINDOWS && attributes.isOther() && path.toFile().isDirectory());
        return directory && !isJunction(path, attributes);
    }

    /**
     * On Windows, files that are managed by a cloud storage like OneDrive count as "other" files. On all other systems, those are devices and similar, which never can be read like files.
     *
     * @return If this is a file and no link to one.
     */
    static boolean isRealFile(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
        return attributes.isRegularFile() || (SystemUtils.IS_OS_WINDOWS && attributes.isOther() && !isJunction(path, attributes) && !isRealDirectory(path, attributes));
    }

    /**
     * @return If the path is a file or a link to one.
     */
    static boolean isFile(@NotNull Path path) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            return attributes.isRegularFile() || isRealFile(path.toRealPath(), attributes);
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @return Where the path leads to if it is a link, also if nothing exists there yet. Otherwise the path itself.
     */
    @NotNull
    static Path resolveLink(@NotNull Path path) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = readAttributes(path);
        } catch (IOException ex) {
            return path;
        }
        if (!isLink(path, attributes)) return path;
        if (Files.exists(path)) return path.toRealPath();
        Path target = path;
        for (int depth = 0; Files.isSymbolicLink(target); depth++) {
            if (depth >= MAX_LINK_DEPTH) throw new FileSystemLoopException(path.toString());
            target = target.resolveSibling(Files.readSymbolicLink(target));
        }
        return target;
    }

    /**
     * Unlike with {@link Files#isSameFile(Path, Path)}, a link and the file it leads to are different entries.
     *
     * @return If both paths are the same entry of the same directory. Their names can only differ in case, on systems that ignore it.
     */
    static boolean isSameEntry(@NotNull Path first, @NotNull Path second) throws IOException {
        if (!PathUtils.getFileName(first).equalsIgnoreCase(PathUtils.getFileName(second)) || !Files.exists(second, LinkOption.NOFOLLOW_LINKS)) return false;
        Path firstParent = first.toAbsolutePath().getParent();
        Path secondParent = second.toAbsolutePath().getParent();
        if ((firstParent == null) || (secondParent == null) || !Files.isSameFile(firstParent, secondParent)) return false;
        if (PathUtils.getFileName(first).equals(PathUtils.getFileName(second))) return true;
        Object firstKey = readAttributes(first).fileKey();
        // Windows has no file keys
        return (firstKey != null) ? firstKey.equals(readAttributes(second).fileKey()) : Files.isSameFile(first, second);
    }

    static void setLastModifiedQuietly(@NotNull Path file, @Nullable FileTime lastModified) {
        if (lastModified == null) return;
        try {
            Files.setLastModifiedTime(file, lastModified);
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Failed to set modification time of file: {}", file, ex);
        }
    }

    /**
     * Finds out if the file system of a directory keeps names apart that only differ in upper and lower case. Creates a file in the directory for a moment, because that also depends on the drive and
     * not only on the system. So the directory has to exist and be writable.
     */
    static boolean isCaseSensitive(@NotNull Path directory) throws IOException {
        Path upperCase = createTempPath(directory.resolve("PERSEPHONE"));
        Files.createFile(upperCase);
        try {
            return !Files.exists(upperCase.resolveSibling(PathUtils.getFileName(upperCase).toLowerCase(Locale.ROOT)));
        } finally {
            discardQuietly(upperCase);
        }
    }

    static boolean supportsPosixPermissions(@NotNull Path file) {
        return file.getFileSystem().supportedFileAttributeViews().contains("posix");
    }

    /**
     * Does nothing if the source doesn't exist or the file system doesn't support permissions.
     */
    static void copyPermissionsQuietly(@NotNull Path source, @NotNull Path target) {
        if (!supportsPosixPermissions(source) || !Files.exists(source)) return;
        try {
            Files.setPosixFilePermissions(target, Files.getPosixFilePermissions(source));
        } catch (IOException | UnsupportedOperationException ex) {
            LOGGER.debug("[PERSEPHONE] Failed to copy permissions of file: {}", source, ex);
        }
    }

    @FunctionalInterface
    interface PathOperation {

        void run(@NotNull Path path) throws IOException;

    }

    @FunctionalInterface
    interface FileOperation<T> {

        T run() throws IOException;

    }

}
