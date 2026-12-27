package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FileCleanupTest {

    @TempDir
    Path directory;

    @BeforeEach
    void createFiles() throws Exception {
        this.createFile("old/oldest.bin", 10, 30);
        this.createFile("old/old.bin", 10, 20);
        this.createFile("new.bin", 10, 1);
        Files.createDirectory(this.directory.resolve("untouched"));
    }

    @Test
    void deletesByAge() throws Exception {
        assertEquals(1, FileCleanup.deleteOlderThan(this.directory, Duration.ofDays(25)));
        assertEquals(List.of("new.bin", "old/", "old/old.bin", "untouched/"), tree(this.directory));
        assertEquals(1, FileCleanup.deleteOlderThan(this.directory, Duration.ofDays(10)));
        assertEquals(List.of("new.bin", "untouched/"), tree(this.directory));
    }

    @Test
    void deletesTheOldestFilesUntilTheSizeFits() throws Exception {
        assertEquals(0, FileCleanup.trimToSize(this.directory, 30L));
        assertEquals(2, FileCleanup.trimToSize(this.directory, 19L));
        assertEquals(List.of("new.bin", "untouched/"), tree(this.directory));
        assertEquals(1, FileCleanup.trimToSize(this.directory, 0L));
        assertTrue(Files.isDirectory(this.directory));
        assertEquals(0, FileCleanup.trimToSize(this.directory.resolve("missing"), 0L));
    }

    private void createFile(String path, int size, int ageDays) throws Exception {
        Path file = writeFile(this.directory.resolve(path), "x".repeat(size));
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofDays(ageDays))));
    }

}
