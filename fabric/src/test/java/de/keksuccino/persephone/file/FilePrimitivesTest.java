package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FilePrimitivesTest {

    @TempDir
    Path directory;

    @Test
    void retriesOnlyWhileAFileCouldBeLocked() throws Exception {
        assertEquals(3, countAttempts(new FileSystemException("locked"), 2));
        assertEquals(2, countAttempts(new AccessDeniedException("locked"), 1));
        assertThrows(FileSystemException.class, () -> countAttempts(new FileSystemException("locked"), 3));
        assertThrows(NoSuchFileException.class, () -> countAttempts(new NoSuchFileException("missing"), 1));
    }

    @Test
    void interruptedRetriesFailWithTheOriginalProblem() {
        Thread.currentThread().interrupt();
        assertThrows(AccessDeniedException.class, () -> countAttempts(new AccessDeniedException("locked"), 1));
        assertTrue(Thread.interrupted());
    }

    private static int countAttempts(IOException failure, int failures) throws IOException {
        AtomicInteger attempts = new AtomicInteger();
        FilePrimitives.retryIfLocked(() -> {
            if (attempts.incrementAndGet() <= failures) throw failure;
            return null;
        }, new long[] {0L, 0L});
        return attempts.get();
    }

    @Test
    void parallelDirectoryMovesGetMerged() throws Exception {
        int threads = 8;
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int round = 0; round < 50; round++) {
                Path target = this.directory.resolve(round + "/target");
                List<Callable<Path>> tasks = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    Path source = writeFile(this.directory.resolve(round + "/source" + i + "/sub/" + i), "").getParent().getParent();
                    tasks.add(() -> FileUtils.move(source, target, FileConflictStrategy.FAIL, null, null));
                }
                for (Future<Path> result : executor.invokeAll(tasks)) result.get();
                assertEquals(threads + 1, tree(target).size());
                assertEquals(1, FileFinder.listEntries(target.getParent()).size());
            }
        }
    }

    @Test
    void parallelOperationsNeverReplaceEachOther() throws Exception {
        int threads = 8;
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int round = 0; round < 50; round++) {
                Path target = this.directory.resolve(round + "/target.txt");
                List<Callable<Path>> tasks = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    Path source = writeFile(this.directory.resolve(round + "/source" + i), String.valueOf(i));
                    boolean copy = (i % 2) == 0;
                    tasks.add(() -> copy ? FileUtils.copy(source, target, FileConflictStrategy.RENAME, null, null) : FileUtils.move(source, target, FileConflictStrategy.RENAME, null, null));
                }
                Set<String> contents = new HashSet<>();
                for (Future<Path> result : executor.invokeAll(tasks)) contents.add(Files.readString(result.get()));
                assertEquals(threads, contents.size());
            }
        }
    }

    /**
     * Windows marks junctions and directories of a cloud storage in the same way, so this simulates that mark for normal directories and links.
     */
    @Test
    void onlyDirectoriesThatLeadSomewhereElseAreJunctions() throws Exception {
        Path real = Files.createDirectory(this.directory.resolve("real"));
        Path link = this.directory.resolve("link");
        createLinkOrSkip(link, real);
        BasicFileAttributes original = Files.readAttributes(real, BasicFileAttributes.class);
        assertTrue(FilePrimitives.isRealDirectory(real, new MarkedDirectoryAttributes(original, true)));
        // Newer Java versions don't report them as directories anymore
        for (boolean directory : new boolean[] {true, false}) {
            BasicFileAttributes marked = new MarkedDirectoryAttributes(original, directory);
            assertFalse(FilePrimitives.isJunction(real, marked));
            assertTrue(FilePrimitives.isJunction(link, marked));
            assertTrue(FilePrimitives.isLink(link, marked));
            assertFalse(FilePrimitives.isRealDirectory(link, marked));
            assertFalse(FilePrimitives.isRealFile(link, marked));
        }
        assertFalse(FilePrimitives.isJunction(real, FilePrimitives.readAttributes(real)));
    }

    @Test
    void resolvesChainsOfLinksUpToTheirMissingEnd() throws Exception {
        createLinkOrSkip(this.directory.resolve("first"), Path.of("second"));
        createLinkOrSkip(this.directory.resolve("second"), Path.of("sub/end"));
        createLinkOrSkip(this.directory.resolve("loop"), Path.of("loop"));
        assertEquals(this.directory.resolve("sub/end"), FilePrimitives.resolveLink(this.directory.resolve("first")));
        assertEquals(this.directory.resolve("missing"), FilePrimitives.resolveLink(this.directory.resolve("missing")));
        assertThrows(FileSystemLoopException.class, () -> FilePrimitives.resolveLink(this.directory.resolve("loop")));
    }

    private record MarkedDirectoryAttributes(BasicFileAttributes original, boolean directory) implements BasicFileAttributes {

        @Override public FileTime lastModifiedTime() { return this.original.lastModifiedTime(); }
        @Override public FileTime lastAccessTime() { return this.original.lastAccessTime(); }
        @Override public FileTime creationTime() { return this.original.creationTime(); }
        @Override public boolean isRegularFile() { return false; }
        @Override public boolean isDirectory() { return this.directory; }
        @Override public boolean isSymbolicLink() { return false; }
        @Override public boolean isOther() { return true; }
        @Override public long size() { return this.original.size(); }
        @Override public Object fileKey() { return this.original.fileKey(); }

    }

}
