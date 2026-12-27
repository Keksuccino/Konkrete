package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;

import static de.keksuccino.persephone.file.FileTestSupport.writeFile;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers the small classes that describe files and file operations: {@link HashAlgorithm}, {@link FileSnapshot} and {@link FileTaskProgress}.
 */
class FileStateTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({
            "MD5,900150983cd24fb0d6963f7d28e17f72",
            "SHA_1,a9993e364706816aba3e25717850c26c9cd0d89d",
            "SHA_256,ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            "SHA_512,ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f"})
    void hashesFilesAndData(HashAlgorithm algorithm, String expected) throws Exception {
        Path file = writeFile(this.directory.resolve("abc.txt"), "abc");
        assertEquals(expected, algorithm.hash(file));
        assertEquals(expected, algorithm.hash("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals(expected, algorithm.hashText("abc"));
        assertTrue(algorithm.matches(file, expected.toUpperCase() + "\n"));
        assertFalse(algorithm.matches(writeFile(file, "abd"), expected));
    }

    @Test
    void snapshotsNoticeEveryKindOfChange() throws Exception {
        Path file = this.directory.resolve("file.txt");
        FileSnapshot missing = FileSnapshot.of(file);
        assertFalse(missing.exists() || missing.hasChanged());
        writeFile(file, "abc");
        assertTrue(missing.hasChanged());
        FileSnapshot snapshot = FileSnapshot.of(file);
        assertTrue(snapshot.exists());
        assertFalse(snapshot.hasChanged());
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_000_000L));
        assertTrue(snapshot.hasChanged());
        snapshot = FileSnapshot.of(file);
        Files.delete(file);
        assertTrue(snapshot.hasChanged());
    }

    @Test
    void progressStaysInRangeAndEstimatesTheRemainingTime() {
        AtomicLong clock = new AtomicLong(5_000L);
        FileTaskProgress progress = new FileTaskProgress(clock::get);
        progress.addProcessedBytes(25L);
        assertEquals(0.0F, progress.getProgress());
        progress.addTotalBytes(100L);
        progress.addTotalBytes(-1L);
        assertEquals(0.25F, progress.getProgress());
        assertEquals(-1L, progress.getEstimatedRemainingMs());
        clock.addAndGet(1_000L);
        assertEquals(3_000L, progress.getEstimatedRemainingMs());
        progress.addProcessedBytes(1_000L);
        assertEquals(1.0F, progress.getProgress());
        assertEquals(0L, progress.getEstimatedRemainingMs());
        progress.throwIfCancelled();
        progress.requestCancel();
        assertThrows(CancellationException.class, progress::throwIfCancelled);
    }

}
