package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class ReleasableZipFileTest {

    @TempDir
    Path directory;
    private Path file;
    private byte[] content;

    @BeforeEach
    void createContent() {
        this.file = this.directory.resolve("archive.zip");
        this.content = new byte[(3 * ReleasableZipFile.MAX_LOCKED_READ_BYTES) + 7];
        new Random(1).nextBytes(this.content);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsFilesCompletelyOrOnlyTheirStart(boolean compressed) throws Exception {
        this.writeZip(compressed);
        try (ReleasableZipFile zip = ReleasableZipFile.open(this.file)) {
            assertEquals(List.of("empty", "content"), zip.getEntries().stream().map(ZipEntry::getName).toList());
            assertNull(zip.getEntry("missing"));
            assertEquals(0, zip.readEntry(zip.getEntry("empty"), 0L).length);
            assertArrayEquals(this.content, zip.readEntry(zip.getEntry("content"), this.content.length));
            assertThrows(IOException.class, () -> zip.readEntry(zip.getEntry("content"), this.content.length - 1L));

            byte[] start = new byte[33];
            assertEquals(33, zip.readEntryStart(zip.getEntry("content"), start));
            assertArrayEquals(Arrays.copyOf(this.content, 33), start);
            assertEquals(0, zip.readEntryStart(zip.getEntry("empty"), start));
            try (InputStream in = zip.openEntry(zip.getEntry("content"))) {
                assertEquals(100_000L, in.skip(100_000L));
                assertArrayEquals(Arrays.copyOfRange(this.content, 100_000, this.content.length), in.readAllBytes());
            }
        }
    }

    @Test
    void noticesDamagedFiles() throws Exception {
        this.writeZip(false);
        byte[] bytes = Files.readAllBytes(this.file);
        bytes[bytes.length / 2]++;
        Files.write(this.file, bytes);
        try (ReleasableZipFile zip = ReleasableZipFile.open(this.file)) {
            assertThrows(ZipException.class, () -> zip.readEntry(zip.getEntry("content"), Long.MAX_VALUE));
        }
    }

    @Test
    void closingInAnotherThreadStopsTheReader() throws Exception {
        this.writeZip(true);
        ReleasableZipFile zip = ReleasableZipFile.open(this.file);
        InputStream in = zip.openEntry(zip.getEntry("content"));
        CountDownLatch firstReadDone = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        FutureTask<Integer> reader = new FutureTask<>(() -> {
            assertEquals(this.content[0] & 0xFF, in.read());
            firstReadDone.countDown();
            closed.await();
            assertThrows(IOException.class, in::readAllBytes);
            in.close();
            return 1;
        });
        Thread.ofVirtual().start(reader);
        firstReadDone.await();
        zip.close();
        closed.countDown();
        assertEquals(1, reader.get());
    }

    @Test
    void everythingFailsAfterClosing() throws Exception {
        this.writeZip(true);
        ReleasableZipFile zip = ReleasableZipFile.open(this.file);
        ZipEntry entry = zip.getEntry("content");
        zip.close();
        zip.close();
        assertThrows(IOException.class, zip::getEntries);
        assertThrows(IOException.class, () -> zip.getEntry("content"));
        assertThrows(IOException.class, () -> zip.readEntry(entry, Long.MAX_VALUE));
        assertThrows(IOException.class, () -> zip.readEntryStart(entry, new byte[4]));
    }

    private void writeZip(boolean compressed) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(this.file))) {
            for (String name : List.of("empty", "content")) {
                byte[] bytes = name.equals("empty") ? new byte[0] : this.content;
                ZipEntry entry = new ZipEntry(name);
                if (!compressed) {
                    CRC32 checksum = new CRC32();
                    checksum.update(bytes);
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(bytes.length);
                    entry.setCrc(checksum.getValue());
                }
                out.putNextEntry(entry);
                out.write(bytes);
                out.closeEntry();
            }
        }
    }

}
