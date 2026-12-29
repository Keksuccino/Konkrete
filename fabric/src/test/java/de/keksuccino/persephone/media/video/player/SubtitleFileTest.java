package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ByteSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Subtitle files that have to get downloaded.
 */
@Timeout(20)
class SubtitleFileTest {

    private static final byte[] DATA = {1, 2, 3};

    private static void check(@NotNull ByteSource bytes) throws IOException {
        assertEquals(DATA.length, bytes.size());
        byte[] read = new byte[1];
        assertEquals(1, bytes.read(2L, read, 0, 1));
        assertEquals(3, read[0]);
    }

    @Test
    void waitingForASlowDownloadCanGetCancelledWithoutStoppingIt() throws IOException {
        CountDownLatch answer = new CountDownLatch(1);
        AtomicInteger downloads = new AtomicInteger();
        SubtitleFile file = SubtitleFile.ofStream(() -> {
            downloads.incrementAndGet();
            try {
                answer.await();
            } catch (InterruptedException ex) {
                throw new IOException(ex);
            }
            return new ByteArrayInputStream(DATA);
        }, "test");
        for (int i = 0; i < 3; i++) {
            AtomicInteger checks = new AtomicInteger();
            assertThrows(PacketReader.CancelledException.class, () -> file.open(() -> checks.incrementAndGet() > 1));
        }
        answer.countDown();
        check(file.open(() -> false));
        check(file.open(() -> true));
        assertEquals(1, downloads.get());
    }

    @Test
    void failedDownloadsTellTheReasonAndGetTriedAgain() throws IOException {
        AtomicInteger downloads = new AtomicInteger();
        SubtitleFile file = SubtitleFile.ofStream(() -> {
            if (downloads.incrementAndGet() == 1) throw new FileNotFoundException("test");
            if (downloads.get() == 2) throw new IllegalStateException("test");
            return new ByteArrayInputStream(DATA);
        }, "test");
        assertThrows(FileNotFoundException.class, () -> file.open(() -> false));
        assertThrows(IOException.class, () -> file.open(() -> false));
        check(file.open(() -> false));
    }

}
