package de.keksuccino.persephone.file;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Copies, moves, deletes and measures files and complete directories. {@link FileUtils} has the public versions with their documentation.
 */
final class FileTreeOperations {

    private static final Logger LOGGER = LogManager.getLogger();

    private FileTreeOperations() {
    }

    // ---------------------------------------- Copying ----------------------------------------

    @NotNull
    static Path copy(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        // Only links inside of the source get copied as links
        Path root = FilePrimitives.resolveLink(source);
        Predicate<Path> rootFilter = translateFilter(source, root, filter);
        if (FilePrimitives.isRealDirectory(root, FilePrimitives.readAttributes(root))) requireMergeable(root, target);
        if (progress != null) progress.addTotalBytes(measure(root, rootFilter, progress));
        FileUtils.createParentDirectories(target);
        Path copy = copyEntry(root, target, conflicts, rootFilter, progress, null);
        return (copy != null) ? copy : target;
    }

    /**
     * @param copied Collects everything that got copied, with the content of directories before the directories themselves.
     * @return The path of the copy, or NULL if it got skipped.
     */
    @Nullable
    private static Path copyEntry(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress, @Nullable List<CopiedEntry> copied) throws IOException {
        if (progress != null) progress.throwIfCancelled();
        BasicFileAttributes attributes = FilePrimitives.readAttributes(source);
        boolean directory = FilePrimitives.isRealDirectory(source, attributes);
        boolean link = FilePrimitives.isLink(source, attributes);
        Path freeTarget = isAlreadyThere(source, directory, link, target, conflicts) ? null : FilePrimitives.resolveConflict(target, directory, link, conflicts);
        if (freeTarget == null) {
            if (progress != null) progress.addProcessedBytes(measure(source, filter, progress));
            return null;
        }
        Path copy;
        if (!directory) {
            copy = FilePrimitives.place(target, conflicts, tempPath -> copySingle(source, attributes, link, tempPath, progress));
        } else if (!freeTarget.equals(target) || (Files.exists(freeTarget, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(freeTarget))) {
            // The directory gets another name or replaces a file. Until it is complete, the name isn't taken and the file has to stay.
            return FilePrimitives.place(target, conflicts, tempPath -> copyEntry(source, tempPath, FileConflictStrategy.FAIL, filter, progress, copied));
        } else {
            boolean created = prepareDirectory(source, target);
            for (Path child : listChildren(source)) {
                if ((filter == null) || filter.test(child)) copyEntry(child, target.resolve(PathUtils.getFileName(child)), conflicts, filter, progress, copied);
            }
            // Only now, because nothing can get created in a read-only directory
            if (created) FilePrimitives.copyPermissionsQuietly(source, target);
            copy = target;
        }
        if ((copied != null) && (copy != null)) copied.add(new CopiedEntry(source, directory, attributes));
        return copy;
    }

    /**
     * Copies a file or link to a path that doesn't exist yet.
     */
    private static void copySingle(@NotNull Path source, @NotNull BasicFileAttributes attributes, boolean link, @NotNull Path target, @Nullable FileTaskProgress progress) throws IOException {
        if (attributes.isSymbolicLink()) {
            Files.copy(source, target, LinkOption.NOFOLLOW_LINKS);
        } else if (link) {
            // Java would copy a junction as empty directory. A symbolic link leads to the same place.
            Files.createSymbolicLink(target, source.toRealPath());
        } else {
            if ((progress == null) || !FilePrimitives.isRealFile(source, attributes)) {
                // Lets the system copy the file, which is a lot faster and even instant on some file systems
                Files.copy(source, target);
            } else {
                FilePrimitives.createFileLike(source, target);
                try (InputStream in = Files.newInputStream(source); OutputStream out = Files.newOutputStream(target, StandardOpenOption.WRITE)) {
                    FileUtils.transfer(in, out, progress);
                }
            }
            FilePrimitives.copyPermissionsQuietly(source, target);
            FilePrimitives.setLastModifiedQuietly(target, attributes.lastModifiedTime());
        }
    }

    // ---------------------------------------- Moving ----------------------------------------

    @NotNull
    static Path move(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        BasicFileAttributes attributes = FilePrimitives.readAttributes(source);
        if (FilePrimitives.isSameEntry(source, target)) {
            // Only the case of the name changes at most. That is no conflict, even if the file system sees both names as the same file.
            FilePrimitives.rename(source, target);
            return target;
        }
        if ((conflicts == FileConflictStrategy.OVERWRITE) && FilePrimitives.isLink(source, attributes) && Files.exists(source) && Files.exists(target) && Files.isSameFile(source, target)) {
            throw new FileSystemException(source.toString(), target.toString(), "Can't replace a file or directory with a link to itself");
        }
        if (FilePrimitives.isRealDirectory(source, attributes)) requireMergeable(source, target);
        long size = 0L;
        if (progress != null) {
            size = measure(source, filter, progress);
            progress.addTotalBytes(size);
        }
        FileUtils.createParentDirectories(target);
        Path moved = moveEntry(source, size, target, conflicts, filter, progress);
        return (moved != null) ? moved : target;
    }

    /**
     * @param size The size of everything that passes the filter. Only needed if there is a progress.
     * @return The new path, or NULL if it got skipped.
     */
    @Nullable
    private static Path moveEntry(@NotNull Path source, long size, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        if (progress != null) progress.throwIfCancelled();
        BasicFileAttributes attributes = FilePrimitives.readAttributes(source);
        boolean directory = FilePrimitives.isRealDirectory(source, attributes);
        boolean link = FilePrimitives.isLink(source, attributes);
        Path freeTarget = isAlreadyThere(source, directory, link, target, conflicts) ? null : FilePrimitives.resolveConflict(target, directory, link, conflicts);
        if (freeTarget == null) {
            if (progress != null) progress.addProcessedBytes(size);
            return null;
        }
        if (directory && ((filter != null) || Files.isDirectory(freeTarget))) {
            return moveContent(source, freeTarget, conflicts, filter, progress);
        }
        try {
            return moveComplete(source, size, target, conflicts, progress);
        } catch (FileAlreadyExistsException ex) {
            // Another thread can create the target directory in the meantime. Then there are two directories to merge, like if it always had been there.
            if (!directory || !Files.isDirectory(target)) throw ex;
            return moveContent(source, target, conflicts, null, progress);
        }
    }

    /**
     * Moves something as a whole, without merging directories.
     */
    @Nullable
    private static Path moveComplete(@NotNull Path source, long size, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable FileTaskProgress progress) throws IOException {
        Path moved;
        try {
            moved = FilePrimitives.settle(source, target, conflicts);
            if (progress != null) progress.addProcessedBytes(size);
        } catch (AtomicMoveNotSupportedException ex) {
            // The target is on another drive
            List<CopiedEntry> copied = new ArrayList<>();
            moved = FilePrimitives.place(target, conflicts, tempPath -> copyEntry(source, tempPath, FileConflictStrategy.FAIL, null, progress, copied));
            if (moved != null) deleteCopied(copied);
        }
        return moved;
    }

    /**
     * Moves everything in a directory one by one, and deletes the directory after it if nothing is left in it. If this fails in the middle, nothing gets moved back.
     *
     * @param target An existing directory or a free path.
     */
    @NotNull
    private static Path moveContent(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        // Without this, the file would be gone even if moving fails halfway or the filter leaves out everything
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(target)) throw new FileAlreadyExistsException(target.toString(), null, "Can't replace a file with only a part of a directory");
        boolean created = prepareDirectory(source, target);
        for (Path child : listChildren(source)) {
            if ((filter != null) && !filter.test(child)) continue;
            moveEntry(child, (progress != null) ? measure(child, filter, progress) : 0L, target.resolve(PathUtils.getFileName(child)), conflicts, filter, progress);
        }
        if (created) FilePrimitives.copyPermissionsQuietly(source, target);
        FilePrimitives.deleteIfEmpty(source);
        return target;
    }

    static void replaceDirectory(@NotNull Path newDirectory, @NotNull Path target) throws IOException {
        // A moved link can lead to somewhere else or nowhere, and the old directory would be gone already then
        if (!FilePrimitives.isRealDirectory(newDirectory, FilePrimitives.readAttributes(newDirectory))) throw new NotDirectoryException(newDirectory.toString());
        Path root = FilePrimitives.resolveLink(target);
        boolean exists = Files.exists(root, LinkOption.NOFOLLOW_LINKS);
        if (exists && !Files.isDirectory(root)) throw new NotDirectoryException(root.toString());
        requireSeparate(newDirectory, root);
        FileUtils.createParentDirectories(root);
        // Everything that takes time or can fail easily happens before the old directory gets touched. After that, there are only two renames left.
        Path staged = FilePrimitives.createTempPath(root);
        List<CopiedEntry> copied = null;
        try {
            FilePrimitives.rename(newDirectory, staged);
        } catch (AtomicMoveNotSupportedException ex) {
            copied = new ArrayList<>();
            try {
                copyEntry(newDirectory, staged, FileConflictStrategy.FAIL, null, null, copied);
            } catch (IOException | RuntimeException copyEx) {
                FileUtils.deleteQuietly(staged);
                throw copyEx;
            }
        }
        Path backup = null;
        try {
            if (exists) backup = FileBackups.moveToBackup(root);
            FilePrimitives.rename(staged, root);
        } catch (IOException | RuntimeException ex) {
            if (backup != null) restore(backup, root, ex);
            if (copied == null) {
                restore(staged, newDirectory, ex);
            } else {
                FileUtils.deleteQuietly(staged);
            }
            throw ex;
        }
        if (backup != null) FilePrimitives.discardQuietly(backup);
        if (copied == null) return;
        try {
            deleteCopied(copied);
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Replaced a directory, but failed to delete the source of its new content: {}", newDirectory, ex);
        }
    }

    private static void restore(@NotNull Path currentPath, @NotNull Path originalPath, @NotNull Exception cause) {
        try {
            FilePrimitives.rename(currentPath, originalPath);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to restore directory: {}. Its content still exists at: {}", originalPath, currentPath, ex);
            cause.addSuppressed(ex);
        }
    }

    // ---------------------------------------- Deleting ----------------------------------------

    static void delete(@NotNull Path path, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = FilePrimitives.readAttributes(path);
        } catch (NoSuchFileException ex) {
            return;
        }
        long size = 0L;
        if (progress != null) {
            size = measure(path, filter, progress);
            progress.addTotalBytes(size);
        }
        if (FilePrimitives.isRealDirectory(path, attributes)) {
            deleteContent(path, filter, progress);
            if (filter == null) {
                FilePrimitives.deleteSingle(path);
            } else {
                FilePrimitives.deleteIfEmpty(path);
            }
        } else {
            FilePrimitives.deleteSingle(path);
            if (progress != null) progress.addProcessedBytes(size);
        }
    }

    static void clear(@NotNull Path directory, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        FileUtils.createDirectory(directory);
        Path root = FilePrimitives.resolveLink(directory);
        Predicate<Path> rootFilter = translateFilter(directory, root, filter);
        if (progress != null) progress.addTotalBytes(measure(root, rootFilter, progress));
        deleteContent(root, rootFilter, progress);
    }

    /**
     * Ignores everything that disappears while this runs, because then there is nothing left to delete.
     */
    private static void deleteContent(@NotNull Path root, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {

            @Override
            public @NotNull FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attributes) throws IOException {
                if (progress != null) progress.throwIfCancelled();
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                if ((filter != null) && !filter.test(dir)) return FileVisitResult.SKIP_SUBTREE;
                if (!FilePrimitives.isJunction(dir, attributes)) return FileVisitResult.CONTINUE;
                // Only deletes the junction. Going into it would delete the files it leads to.
                FilePrimitives.deleteSingle(dir);
                return FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) throws IOException {
                if (progress != null) progress.throwIfCancelled();
                if ((filter != null) && !filter.test(file)) return FileVisitResult.CONTINUE;
                FilePrimitives.deleteSingle(file);
                if ((progress != null) && FilePrimitives.isRealFile(file, attributes)) progress.addProcessedBytes(attributes.size());
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException ex) throws IOException {
                if (ex instanceof NoSuchFileException) return FileVisitResult.CONTINUE;
                throw ex;
            }

            @Override
            public @NotNull FileVisitResult postVisitDirectory(@NotNull Path dir, @Nullable IOException ex) throws IOException {
                if ((ex != null) && !(ex instanceof NoSuchFileException)) throw ex;
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                if (filter == null) {
                    FilePrimitives.deleteSingle(dir);
                } else {
                    FilePrimitives.deleteIfEmpty(dir);
                }
                return FileVisitResult.CONTINUE;
            }

        });
    }

    /**
     * Deletes the source after moving something to another drive. That takes a moment, so files can change or get added in the meantime. The new place doesn't have
     * these changes, so everything that isn't exactly how it got copied has to stay.
     */
    static void deleteCopied(@NotNull List<CopiedEntry> copied) throws IOException {
        IOException failure = null;
        for (CopiedEntry entry : copied) {
            try {
                if (entry.directory()) {
                    FilePrimitives.deleteIfEmpty(entry.path());
                } else if (entry.isUnchanged()) {
                    FilePrimitives.deleteSingle(entry.path());
                }
            } catch (NoSuchFileException ignored) {
                // Someone else deleted it already
            } catch (IOException ex) {
                if (failure == null) {
                    failure = ex;
                } else {
                    failure.addSuppressed(ex);
                }
            }
        }
        if (failure != null) throw failure;
    }

    // ---------------------------------------- Measuring ----------------------------------------

    /**
     * Sums up the size of all files. Links count as empty, and everything that can't get read gets left out.
     *
     * @param cancellation Only gets used to cancel the operation.
     */
    static long measure(@NotNull Path root, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress cancellation) throws IOException {
        AtomicLong size = new AtomicLong();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {

            @Override
            public @NotNull FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attributes) {
                if (cancellation != null) cancellation.throwIfCancelled();
                if (FilePrimitives.isJunction(dir, attributes)) return FileVisitResult.SKIP_SUBTREE;
                return ((filter == null) || dir.equals(root) || filter.test(dir)) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) {
                if (cancellation != null) cancellation.throwIfCancelled();
                if (FilePrimitives.isRealFile(file, attributes) && ((filter == null) || file.equals(root) || filter.test(file))) size.addAndGet(attributes.size());
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException ex) {
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult postVisitDirectory(@NotNull Path dir, @Nullable IOException ex) {
                return FileVisitResult.CONTINUE;
            }

        });
        return size.get();
    }

    // ---------------------------------------- Helpers ----------------------------------------

    /**
     * If the source is a link, operations work with the directory it leads to. Filters should still get paths inside of the directory the caller knows.
     */
    @Nullable
    static Predicate<Path> translateFilter(@NotNull Path source, @NotNull Path root, @Nullable Predicate<Path> filter) {
        return ((filter == null) || source.equals(root)) ? filter : path -> filter.test(source.resolve(root.relativize(path)));
    }

    /**
     * Makes sure that the target directory exists and that the content of the source can go into it.
     *
     * @return If the target didn't exist. The caller has to copy the permissions of the source then, once everything is in it.
     */
    private static boolean prepareDirectory(@NotNull Path source, @NotNull Path target) throws IOException {
        if (Files.isDirectory(target)) {
            // An existing link can lead back into the source, which would copy the source into itself again and again
            if (FilePrimitives.isLink(target, FilePrimitives.readAttributes(target))) requireMergeable(source, target);
            return false;
        }
        try {
            FilePrimitives.createDirectoryLike(source, target);
            return true;
        } catch (FileAlreadyExistsException ex) {
            // Another thread was faster
            if (!Files.isDirectory(target)) throw ex;
            return false;
        }
    }

    /**
     * Unlike {@link FileFinder#listEntries(Path)}, this fails if anything can't get read, so nothing gets left out without anyone noticing.
     */
    @NotNull
    private static List<Path> listChildren(@NotNull Path directory) throws IOException {
        List<Path> children = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path child : stream) {
                // Files that get written right now can disappear at any moment
                if (!FilePrimitives.isTempPath(child)) children.add(child);
            }
        } catch (DirectoryIteratorException ex) {
            throw ex.getCause();
        }
        return children;
    }

    /**
     * Links can make two different paths lead to the same file, and replacing a file with itself or with a link to itself would destroy it.
     *
     * @return If the target is the same file or directory as the source already, so there is nothing to do.
     */
    private static boolean isAlreadyThere(@NotNull Path source, boolean directory, boolean link, @NotNull Path target, @NotNull FileConflictStrategy conflicts) throws IOException {
        if (!Files.exists(target) || !Files.exists(source) || !Files.isSameFile(source, target)) return false;
        if (directory) return true;
        // With these, nothing ever gets replaced
        if ((conflicts == FileConflictStrategy.RENAME) || (conflicts == FileConflictStrategy.FAIL)) return false;
        // A real file can replace a link to itself
        return link || !Files.isSymbolicLink(target);
    }

    private static void requireMergeable(@NotNull Path directory, @NotNull Path target) throws IOException {
        Path realDirectory = ConfinedPathResolver.projectRealPath(directory);
        // Everything else gets replaced, so it doesn't matter where it leads to. It can even be a broken link.
        Path realTarget = Files.isDirectory(target) ? target.toRealPath() : ConfinedPathResolver.projectRealPath(target.toAbsolutePath().getParent()).resolve(PathUtils.getFileName(target));
        if (realTarget.startsWith(realDirectory)) throw new FileSystemException(directory.toString(), target.toString(), "Can't copy or move a directory into itself");
        if (!realDirectory.startsWith(realTarget)) return;
        // Merging a directory into one of its parents works, unless something in it would end up at its own path and get mixed up with it
        Path ownName = realTarget.relativize(realDirectory).getName(0);
        if (Files.exists(realDirectory.resolve(ownName), LinkOption.NOFOLLOW_LINKS)) {
            throw new FileSystemException(directory.toString(), target.toString(), "Can't merge a directory into its parent directory, because it contains something with the name of itself");
        }
    }

    private static void requireSeparate(@NotNull Path first, @NotNull Path second) throws IOException {
        Path realFirst = ConfinedPathResolver.projectRealPath(first);
        Path realSecond = ConfinedPathResolver.projectRealPath(second);
        if (realFirst.startsWith(realSecond) || realSecond.startsWith(realFirst)) throw new FileSystemException(first.toString(), second.toString(), "One directory is inside of the other one");
    }

    /**
     * @param attributes How it was right before it got copied.
     */
    record CopiedEntry(@NotNull Path path, boolean directory, @NotNull BasicFileAttributes attributes) {

        private boolean isUnchanged() throws IOException {
            BasicFileAttributes current = FilePrimitives.readAttributes(this.path);
            return (current.size() == this.attributes.size()) && current.lastModifiedTime().equals(this.attributes.lastModifiedTime()) && Objects.equals(current.fileKey(), this.attributes.fileKey());
        }

    }

}
