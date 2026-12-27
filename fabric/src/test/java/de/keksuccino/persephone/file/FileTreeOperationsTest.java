package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Copies, moves and deletes through the public methods of {@link FileUtils}.
 */
class FileTreeOperationsTest {

    @TempDir
    Path directory;
    private Path source;
    private Path target;

    @BeforeEach
    void createSource() throws Exception {
        this.source = this.directory.resolve("source");
        this.target = this.directory.resolve("target");
        writeFile(this.source.resolve("a.txt"), "new a");
        writeFile(this.source.resolve("sub/b.txt"), "new b");
        Files.createDirectory(this.source.resolve("empty"));
    }

    @Test
    void copiesDirectoriesWithTimesAndPermissions() throws Exception {
        FileTime time = FileTime.fromMillis(1_600_000_000_000L);
        Files.setLastModifiedTime(this.source.resolve("a.txt"), time);
        for (FileTaskProgress progress : new FileTaskProgress[] {null, new FileTaskProgress()}) {
            boolean posix = this.source.getFileSystem().supportedFileAttributeViews().contains("posix");
            if (posix) Files.setPosixFilePermissions(this.source.resolve("a.txt"), PosixFilePermissions.fromString("rwxrw--w-"));
            Path copy = this.directory.resolve("copies/" + (progress != null));
            assertEquals(copy, FileUtils.copy(this.source, copy, FileConflictStrategy.FAIL, null, progress));
            assertEquals(tree(this.source), tree(copy));
            assertEquals("new b", Files.readString(copy.resolve("sub/b.txt")));
            assertEquals(time, Files.getLastModifiedTime(copy.resolve("a.txt")));
            if (posix) assertEquals("rwxrw--w-", PosixFilePermissions.toString(Files.getPosixFilePermissions(copy.resolve("a.txt"))));
            if (progress != null) assertEquals(10L, progress.getProcessedBytes());
            if (progress != null) assertEquals(10L, progress.getTotalBytes());
        }
    }

    @Test
    void copyConflictsFollowTheStrategy() throws Exception {
        for (FileConflictStrategy conflicts : FileConflictStrategy.values()) {
            Path copy = this.directory.resolve(conflicts.name());
            writeFile(copy.resolve("a.txt"), "old a");
            writeFile(copy.resolve("other.txt"), "other");
            if (conflicts == FileConflictStrategy.FAIL) {
                assertThrows(FileAlreadyExistsException.class, () -> FileUtils.copy(this.source, copy, conflicts, null, null));
            } else {
                FileUtils.copy(this.source, copy, conflicts, null, null);
                assertEquals("new b", Files.readString(copy.resolve("sub/b.txt")));
            }
            assertEquals((conflicts == FileConflictStrategy.OVERWRITE) ? "new a" : "old a", Files.readString(copy.resolve("a.txt")));
            assertEquals("other", Files.readString(copy.resolve("other.txt")));
            assertEquals(conflicts == FileConflictStrategy.RENAME, Files.exists(copy.resolve("a_1.txt")));
        }
        assertEquals("a_1.txt", FileUtils.copy(this.source.resolve("a.txt"), this.source.resolve("a.txt"), FileConflictStrategy.RENAME, null, null).getFileName().toString());
    }

    @Test
    void neverReplacesADirectoryWithAFile() throws Exception {
        writeFile(this.target.resolve("important.txt"), "important");
        assertThrows(FileAlreadyExistsException.class, () -> FileUtils.copy(this.source.resolve("a.txt"), this.target));
        assertThrows(FileAlreadyExistsException.class, () -> FileUtils.move(this.source.resolve("a.txt"), this.target));
        assertEquals("important", Files.readString(this.target.resolve("important.txt")));
        assertTrue(Files.exists(this.source.resolve("a.txt")));
    }

    @Test
    void refusesToCopyOrMoveADirectoryIntoItself() throws Exception {
        List<String> before = tree(this.source);
        assertThrows(FileSystemException.class, () -> FileUtils.copy(this.source, this.source.resolve("sub/copy")));
        assertThrows(FileSystemException.class, () -> FileUtils.copy(this.source, this.source));
        assertThrows(FileSystemException.class, () -> FileUtils.move(this.source, this.source.resolve("sub/moved")));
        assertEquals(before, tree(this.source));
    }

    @Test
    void filtersDecideAboutEverythingInsideTheSource() throws Exception {
        FileUtils.copy(this.source, this.target, FileConflictStrategy.FAIL, path -> !path.endsWith("sub"), null);
        assertEquals(List.of("a.txt", "empty/"), tree(this.target));
        FileUtils.move(this.source, this.target, FileConflictStrategy.OVERWRITE, path -> !path.endsWith("a.txt"), null);
        assertEquals(List.of("a.txt", "empty/", "sub/", "sub/b.txt"), tree(this.target));
        assertEquals(List.of("a.txt"), tree(this.source));
        FileUtils.delete(this.target, path -> !path.endsWith("b.txt"), null);
        assertEquals(List.of("sub/", "sub/b.txt"), tree(this.target));
    }

    @Test
    void linksStayLinksAndTheirTargetsAreNeverTouched() throws Exception {
        Path outside = writeFile(this.directory.resolve("outside/keep.txt"), "keep").getParent();
        createLinkOrSkip(this.source.resolve("link"), outside);
        createLinkOrSkip(this.source.resolve("broken"), outside.resolve("missing"));
        FileUtils.copy(this.source, this.target);
        assertEquals(outside, Files.readSymbolicLink(this.target.resolve("link")));
        assertTrue(Files.isSymbolicLink(this.target.resolve("broken")));
        assertEquals(10L, FileUtils.getSize(this.target));
        FileUtils.delete(this.target);
        FileUtils.clearDirectory(this.source);
        assertFalse(Files.exists(this.target));
        assertEquals(List.of(), tree(this.source));
        assertEquals(List.of("keep.txt"), tree(outside));
    }

    @Test
    void linkedDirectoriesWorkAsSourceButOnlyTheLinkGetsDeleted() throws Exception {
        Path link = this.directory.resolve("link");
        createLinkOrSkip(link, this.source);
        FileUtils.copy(link, this.target);
        assertEquals(tree(this.source), tree(this.target));
        assertThrows(FileSystemException.class, () -> FileUtils.move(link, this.source));
        FileTaskProgress progress = new FileTaskProgress();
        FileUtils.delete(link, null, progress);
        assertEquals(0L, progress.getTotalBytes());
        assertFalse(Files.exists(link, LinkOption.NOFOLLOW_LINKS));
        assertEquals(tree(this.target), tree(this.source));
    }

    @Test
    void movesAndMergesDirectories() throws Exception {
        writeFile(this.target.resolve("a.txt"), "old a");
        writeFile(this.target.resolve("sub/c.txt"), "c");
        assertEquals(this.target, FileUtils.move(this.source, this.target, FileConflictStrategy.SKIP, null, null));
        assertEquals("old a", Files.readString(this.target.resolve("a.txt")));
        assertEquals(List.of("a.txt", "empty/", "sub/", "sub/b.txt", "sub/c.txt"), tree(this.target));
        assertEquals(List.of("a.txt"), tree(this.source));
        FileTaskProgress progress = new FileTaskProgress();
        FileUtils.move(this.source, this.target, FileConflictStrategy.OVERWRITE, null, progress);
        assertEquals("new a", Files.readString(this.target.resolve("a.txt")));
        assertFalse(Files.exists(this.source));
        assertEquals(1.0F, progress.getProgress());
        assertThrows(NoSuchFileException.class, () -> FileUtils.move(this.source, this.target));
    }

    @Test
    void renamesFilesWhenOnlyTheCaseChanges() throws Exception {
        Path upperCase = this.source.resolve("A.TXT");
        FileUtils.move(this.source.resolve("a.txt"), upperCase);
        assertTrue(tree(this.source).contains("A.TXT"));
        assertFalse(tree(this.source).contains("a.txt"));
        assertEquals("new a", Files.readString(upperCase));
    }

    @Test
    void movesToAnotherDrive() throws Exception {
        Path otherDrive = this.createDirectoryOnOtherDrive();
        try {
            List<String> before = tree(this.source);
            FileTaskProgress progress = new FileTaskProgress();
            FileUtils.move(this.source, otherDrive.resolve("moved"), FileConflictStrategy.FAIL, null, progress);
            assertEquals(before, tree(otherDrive.resolve("moved")));
            assertFalse(Files.exists(this.source));
            assertEquals(10L, progress.getProcessedBytes());
            FileUtils.move(otherDrive.resolve("moved/a.txt"), writeFile(this.target.resolve("a.txt"), "old"));
            assertEquals("new a", Files.readString(this.target.resolve("a.txt")));
            assertEquals(List.of("moved/", "moved/empty/", "moved/sub/", "moved/sub/b.txt"), tree(otherDrive));
        } finally {
            FileUtils.delete(otherDrive);
        }
    }

    /**
     * After moving something to another drive, this deletes the source. The game can change files while they get copied, and these changes only exist in the source.
     */
    @Test
    void onlyDeletesWhatReallyGotCopied() throws Exception {
        writeFile(this.source.resolve("sub/changed.txt"), "old");
        List<FileTreeOperations.CopiedEntry> copied = new ArrayList<>();
        for (String path : List.of("a.txt", "empty", "sub/b.txt", "sub/changed.txt", "sub", "")) {
            Path entry = this.source.resolve(path);
            copied.add(new FileTreeOperations.CopiedEntry(entry, Files.isDirectory(entry), FilePrimitives.readAttributes(entry)));
        }
        writeFile(this.source.resolve("sub/changed.txt"), "changed");
        writeFile(this.source.resolve("empty/added.txt"), "added");
        Files.delete(this.source.resolve("a.txt"));
        FileTreeOperations.deleteCopied(copied);
        assertEquals(List.of("empty/", "empty/added.txt", "sub/", "sub/changed.txt"), tree(this.source));
    }

    @Test
    void replacesDirectoriesFromAnotherDrive() throws Exception {
        Path otherDrive = this.createDirectoryOnOtherDrive();
        try {
            writeFile(otherDrive.resolve("target/old.txt"), "old");
            List<String> newContent = tree(this.source);
            FileUtils.replaceDirectory(this.source, otherDrive.resolve("target"));
            assertEquals(newContent, tree(otherDrive.resolve("target")));
            assertFalse(Files.exists(this.source));
            assertEquals(1, FileFinder.listEntries(otherDrive).size());
        } finally {
            FileUtils.delete(otherDrive);
        }
    }

    /**
     * The temp directory of the system and the project are often on different drives, which is the only way to test this.
     */
    private Path createDirectoryOnOtherDrive() throws IOException {
        Path project = Files.createDirectories(Path.of("build").toAbsolutePath());
        assumeFalse(Files.getFileStore(project).equals(Files.getFileStore(this.directory)), "The project is on the same drive as the temp directory");
        return Files.createTempDirectory(project, "other-drive-test");
    }

    @Test
    void mergingNeverReplacesAFileWithALinkToItself() throws Exception {
        Path real = writeFile(this.target.resolve("options.txt"), "important");
        createLinkOrSkip(this.source.resolve("options.txt"), real);
        createLinkOrSkip(this.target.resolve("a.txt"), this.source.resolve("a.txt"));
        FileUtils.copy(this.source, this.target);
        assertFalse(Files.isSymbolicLink(real));
        assertEquals("important", Files.readString(real));
        assertFalse(Files.isSymbolicLink(this.target.resolve("a.txt")));
        FileUtils.move(this.source, this.target);
        assertEquals("important", Files.readString(real));
        assertEquals("new a", Files.readString(this.target.resolve("a.txt")));
        assertEquals(List.of("options.txt"), tree(this.source));
    }

    @Test
    void copiesLinksToDirectoriesAgainAndAgain() throws Exception {
        Path outside = writeFile(this.directory.resolve("outside/keep.txt"), "keep").getParent();
        createLinkOrSkip(this.source.resolve("link"), outside);
        for (int i = 0; i < 2; i++) FileUtils.copy(this.source, this.target);
        assertEquals(outside, Files.readSymbolicLink(this.target.resolve("link")));
        assertEquals(List.of("keep.txt"), tree(outside));
        // But a file must not cut off the content of a directory
        assertThrows(FileAlreadyExistsException.class, () -> FileUtils.copy(this.source.resolve("a.txt"), this.target.resolve("link")));
    }

    @Test
    void linksInTheTargetNeverLeadToEndlessCopies() throws Exception {
        Files.createDirectory(this.source.resolve("sub/shared"));
        Files.createDirectory(this.target);
        createLinkOrSkip(this.target.resolve("sub"), this.source.resolve("sub/shared"));
        assertThrows(FileSystemException.class, () -> FileUtils.copy(this.source, this.target));
        assertThrows(FileSystemException.class, () -> FileUtils.move(this.source, this.target));
        assertEquals(List.of("sub/", "sub/b.txt", "sub/shared/"), tree(this.source).stream().filter(path -> path.startsWith("sub")).toList());
    }

    @Test
    void replacesBrokenLinksWithDirectories() throws Exception {
        List<String> content = tree(this.source);
        createLinkOrSkip(this.target, this.directory.resolve("missing"));
        FileUtils.copy(this.source, this.target);
        assertFalse(Files.isSymbolicLink(this.target));
        assertEquals(content, tree(this.target));
        try (var entries = Files.list(this.directory)) {
            assertEquals(2L, entries.count());
        }
    }

    @Test
    void neverReplacesADirectoryWithALinkThatCouldBreak() throws Exception {
        Path link = this.directory.resolve("links/new");
        Files.createDirectory(link.getParent());
        createLinkOrSkip(link, Path.of("../source"));
        writeFile(this.target.resolve("old.txt"), "old");
        assertThrows(NotDirectoryException.class, () -> FileUtils.replaceDirectory(link, this.target));
        assertEquals(List.of("old.txt"), tree(this.target));
    }

    @Test
    void neverReplacesAFileWithOnlyAPartOfADirectory() throws Exception {
        writeFile(this.target, "old file");
        assertThrows(FileAlreadyExistsException.class, () -> FileUtils.move(this.source, this.target, FileConflictStrategy.OVERWRITE, path -> false, null));
        assertEquals("old file", Files.readString(this.target));
        FileUtils.move(this.source, this.target);
        assertEquals(List.of("a.txt", "empty/", "sub/", "sub/b.txt"), tree(this.target));
    }

    @Test
    void privateDirectoriesStayPrivate() throws Exception {
        assumePosix(this.directory);
        Files.setPosixFilePermissions(this.source.resolve("sub"), PosixFilePermissions.fromString("rwx------"));
        Files.setPosixFilePermissions(this.source.resolve("empty"), PosixFilePermissions.fromString("r-xr-x---"));
        FileUtils.copy(this.source, this.target);
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(this.target.resolve("sub"))));
        assertEquals("r-xr-x---", PosixFilePermissions.toString(Files.getPosixFilePermissions(this.target.resolve("empty"))));
    }

    @Test
    void movesADirectoryIntoItsParentOnlyIfNothingGetsMixedUp() throws Exception {
        writeFile(this.source.resolve("sub/sub/c.txt"), "inner");
        assertThrows(FileSystemException.class, () -> FileUtils.move(this.source.resolve("sub"), this.source));
        assertThrows(FileSystemException.class, () -> FileUtils.copy(this.source.resolve("sub"), this.source));
        assertEquals("new b", Files.readString(this.source.resolve("sub/b.txt")));
        FileUtils.move(this.source.resolve("sub/sub"), this.source.resolve("empty/c"));
        FileUtils.move(this.source.resolve("sub"), this.source);
        assertEquals(List.of("a.txt", "b.txt", "empty/", "empty/c/", "empty/c/c.txt"), tree(this.source));
    }

    @Test
    void keepsTheOldFileIfReplacingItWithADirectoryFails() throws Exception {
        writeFile(this.target, "old file");
        FileTaskProgress progress = new FileTaskProgress();
        AtomicInteger calls = new AtomicInteger();
        // The filter gets called for every entry while measuring first, and then again while copying
        assertThrows(CancellationException.class, () -> FileUtils.copy(this.source, this.target, FileConflictStrategy.OVERWRITE, path -> {
            if (calls.incrementAndGet() == 6) progress.requestCancel();
            return true;
        }, progress));
        assertEquals("old file", Files.readString(this.target));
        assertEquals(List.of("a.txt", "empty/", "sub/", "sub/b.txt"), tree(this.source));
        FileUtils.copy(this.source, this.target);
        assertEquals(tree(this.source), tree(this.target));
        try (var entries = Files.list(this.directory)) {
            assertEquals(2L, entries.count());
        }
    }

    @Test
    void filtersGetPathsInsideOfLinkedDirectories() throws Exception {
        Path link = this.directory.resolve("link");
        createLinkOrSkip(link, this.source);
        Predicate<Path> filter = path -> !path.equals(link.resolve("sub"));
        FileUtils.copy(link, this.target, FileConflictStrategy.FAIL, filter, null);
        assertEquals(List.of("a.txt", "empty/"), tree(this.target));
        assertEquals(5L, FileUtils.getSize(link, filter, null));
        FileUtils.clearDirectory(link, filter, null);
        assertEquals(List.of("sub/", "sub/b.txt"), tree(this.source));
    }

    @Test
    void failsInsteadOfSilentlyLeavingOutUnreadableContent() throws Exception {
        assumePosix(this.directory);
        assumeNotRoot();
        Files.setPosixFilePermissions(this.source.resolve("sub"), PosixFilePermissions.fromString("r--------"));
        try {
            assertThrows(IOException.class, () -> FileUtils.copy(this.source, this.target));
            assertFalse(FileUtils.deleteQuietly(this.source.resolve("sub/b.txt")));
        } finally {
            Files.setPosixFilePermissions(this.source.resolve("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void parallelDeletesDoNotDisturbEachOther() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            for (int round = 0; round < 20; round++) {
                Path shared = this.directory.resolve("shared" + round);
                for (int i = 0; i < 20; i++) writeFile(shared.resolve(i % 4 + "/" + i), "");
                Callable<Void> task = () -> {
                    FileUtils.delete(shared);
                    return null;
                };
                for (Future<Void> result : executor.invokeAll(List.of(task, task, task, task))) result.get();
                assertFalse(Files.exists(shared));
            }
        }
    }

    @Test
    void cancellingStopsBeforeAnythingChanges() throws Exception {
        FileTaskProgress progress = new FileTaskProgress();
        progress.requestCancel();
        List<String> before = tree(this.source);
        assertThrows(CancellationException.class, () -> FileUtils.copy(this.source, this.target, FileConflictStrategy.FAIL, null, progress));
        assertThrows(CancellationException.class, () -> FileUtils.move(this.source, this.target, FileConflictStrategy.FAIL, null, progress));
        assertThrows(CancellationException.class, () -> FileUtils.delete(this.source, null, progress));
        assertEquals(before, tree(this.source));
        assertFalse(Files.exists(this.target));
    }

    @Test
    void replacesDirectoriesAsAWhole() throws Exception {
        List<String> newContent = tree(this.source);
        writeFile(this.target.resolve("old.txt"), "old");
        FileUtils.replaceDirectory(this.source, this.target);
        assertEquals(newContent, tree(this.target));
        assertFalse(Files.exists(this.source));
        try (var entries = Files.list(this.directory)) {
            assertEquals(1L, entries.count());
        }
        FileUtils.replaceDirectory(this.target, this.source);
        assertEquals(newContent, tree(this.source));
    }

    @Test
    void failedReplacingRestoresTheOldDirectory() throws Exception {
        assumePosix(this.directory);
        assumeNotRoot();
        writeFile(this.target.resolve("old.txt"), "old");
        // Nothing can get moved out of a read-only directory
        Path locked = Files.createDirectories(this.directory.resolve("locked/new"));
        Files.setPosixFilePermissions(locked.getParent(), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertThrows(IOException.class, () -> FileUtils.replaceDirectory(locked, this.target));
        } finally {
            Files.setPosixFilePermissions(locked.getParent(), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertEquals(List.of("old.txt"), tree(this.target));
        assertThrows(NotDirectoryException.class, () -> FileUtils.replaceDirectory(this.source.resolve("a.txt"), this.target));
        assertThrows(FileSystemException.class, () -> FileUtils.replaceDirectory(this.source.resolve("sub"), this.source));
    }

    @Test
    void clearingCreatesMissingDirectoriesAndDeletingIgnoresMissingOnes() throws Exception {
        FileUtils.clearDirectory(this.target);
        assertTrue(Files.isDirectory(this.target));
        FileUtils.delete(this.directory.resolve("missing"));
        assertTrue(FileUtils.deleteQuietly(this.directory.resolve("missing")));
    }

}
