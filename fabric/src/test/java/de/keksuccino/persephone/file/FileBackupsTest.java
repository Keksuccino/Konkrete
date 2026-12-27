package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FileBackupsTest {

    @TempDir
    Path directory;

    @Test
    void keepsOnlyTheNewestBackups() throws Exception {
        Path config = this.directory.resolve("config.txt");
        for (int i = 0; i < 4; i++) {
            Path backup = FileBackups.createBackup(writeFile(config, "version " + i), 2);
            assertEquals("version " + i, Files.readString(backup));
        }
        assertEquals(List.of("config.txt", "config_old_2.txt", "config_old_3.txt"), tree(this.directory));
        assertEquals("version 2", Files.readString(this.directory.resolve("config_old_2.txt")));
    }

    @Test
    void neverDeletesOtherFilesWithSimilarNames() throws Exception {
        Path config = writeFile(this.directory.resolve("config.txt"), "");
        List<String> others = List.of("config_old_copy.txt", "config_old_01.txt", "config_old.json", "config_older.txt", "my_config_old.txt");
        for (String other : others) writeFile(this.directory.resolve(other), "");
        // A directory with the name of a backup blocks the name, but is no backup of a file
        writeFile(this.directory.resolve("config_old.txt/file"), "");
        assertEquals("config_old_1.txt", FileBackups.createBackup(config, 1).getFileName().toString());
        assertEquals("config_old_2.txt", FileBackups.createBackup(config, 1).getFileName().toString());
        assertFalse(Files.exists(this.directory.resolve("config_old_1.txt")));
        assertTrue(Files.exists(this.directory.resolve("config_old.txt/file")));
        assertTrue(tree(this.directory).containsAll(others));
    }

    @Test
    void failedBackupsNeverLookLikeGoodOnes() throws Exception {
        assumePosix(this.directory);
        assumeNotRoot();
        Path data = writeFile(this.directory.resolve("data/a.txt"), "good").getParent();
        FileBackups.createBackup(data, 1);
        Path unreadable = writeFile(data.resolve("b.txt"), "");
        Files.setPosixFilePermissions(unreadable, PosixFilePermissions.fromString("---------"));
        assertThrows(IOException.class, () -> FileBackups.createBackup(data, 1));
        assertEquals(List.of("data/", "data/a.txt", "data/b.txt", "data_old/", "data_old/a.txt"), tree(this.directory));
    }

    @Test
    void otherCasesOfTheNameAreNeverInTheWay() throws Exception {
        writeFile(this.directory.resolve("data_old/precious.txt"), "precious");
        Path data = writeFile(this.directory.resolve("Data/a.txt"), "a").getParent();
        FileUtils.replaceDirectory(writeFile(this.directory.resolve("new/b.txt"), "b").getParent(), data);
        FileBackups.createBackup(data);
        assertEquals("precious", Files.readString(this.directory.resolve("data_old/precious.txt")));
        assertEquals(List.of("b.txt"), tree(data));
    }

    @Test
    void parallelBackupsGetDifferentNumbers() throws Exception {
        Path data = writeFile(this.directory.resolve("data/a.txt"), "a").getParent();
        Callable<Path> task = () -> FileBackups.createBackup(data);
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            Set<Path> backups = new HashSet<>();
            for (Future<Path> backup : executor.invokeAll(Collections.nCopies(40, task))) backups.add(backup.get());
            assertEquals(40, backups.size());
            for (Path backup : backups) assertEquals(List.of("a.txt"), tree(backup));
        }
    }

    @Test
    void movesDirectoriesToBackups() throws Exception {
        Path version = this.directory.resolve("1.21.11");
        writeFile(version.resolve("file"), "");
        assertEquals("1.21.11_old", FileBackups.moveToBackup(version).getFileName().toString());
        assertEquals(List.of("1.21.11_old/", "1.21.11_old/file"), tree(this.directory));
        assertThrows(NoSuchFileException.class, () -> FileBackups.moveToBackup(version));
    }

}
