package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class ReleasableFileInputStreamTest {

    @TempDir
    Path directory;

    @Test
    void readsTheWholeFileInLimitedPieces() throws Exception {
        byte[] content = this.createContent((3 * ReleasableFileInputStream.MAX_READ_BYTES) + 123);
        ByteArrayOutputStream read = new ByteArrayOutputStream();
        try (ReleasableFileInputStream in = this.open(content)) {
            byte[] buffer = new byte[content.length];
            int count;
            while ((count = in.read(buffer, 0, buffer.length)) != -1) {
                assertTrue(count <= ReleasableFileInputStream.MAX_READ_BYTES);
                read.write(buffer, 0, count);
            }
        }
        assertArrayEquals(content, read.toByteArray());
    }

    @Test
    void closingInAnotherThreadStopsTheReader() throws Exception {
        ReleasableFileInputStream in = this.open(this.createContent(4 * ReleasableFileInputStream.MAX_READ_BYTES));
        CountDownLatch firstReadDone = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        FutureTask<Integer> reader = new FutureTask<>(() -> {
            byte[] buffer = new byte[1024];
            assertEquals(buffer.length, in.read(buffer));
            firstReadDone.countDown();
            closed.await();
            assertThrows(IOException.class, () -> in.read(buffer));
            return 1;
        });
        Thread.ofVirtual().start(reader);
        firstReadDone.await();
        in.close();
        closed.countDown();
        assertEquals(1, reader.get());
    }

    @Test
    void everythingFailsAfterClosing() throws Exception {
        ReleasableFileInputStream in = this.open(new byte[100]);
        in.close();
        in.close();
        assertThrows(IOException.class, in::read);
        assertThrows(IOException.class, () -> in.read(new byte[10], 0, 10));
        assertThrows(IOException.class, () -> in.skip(10L));
        assertThrows(IOException.class, in::available);
    }

    private ReleasableFileInputStream open(byte[] content) throws IOException {
        return new ReleasableFileInputStream(Files.write(this.directory.resolve("image.png"), content));
    }

    private byte[] createContent(int length) {
        byte[] content = new byte[length];
        new Random(length).nextBytes(content);
        return content;
    }

}
