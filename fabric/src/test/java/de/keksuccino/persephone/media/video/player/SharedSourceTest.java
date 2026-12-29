package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ByteSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Several readers share one source that still gets downloaded.
 */
@Timeout(20)
class SharedSourceTest {

    private static final int SIZE = 1000;

    private final SlowBytes bytes = new SlowBytes();
    private final SharedSource source = new SharedSource(this.bytes);
    private volatile boolean cancelled;

    @AfterEach
    void closeSource() {
        this.source.close();
    }

    @NotNull
    private CompletableFuture<Integer> read(boolean background, long position, int length) {
        ByteSource reader = this.source.openBytes(() -> this.cancelled, background);
        return CompletableFuture.supplyAsync(() -> {
            try {
                return reader.read(position, new byte[length], 0, length);
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
        });
    }

    @Test
    void waitingSubtitlesNeverStopTheVideo() throws InterruptedException {
        this.bytes.loaded = 100;
        CompletableFuture<Integer> subtitles = this.read(true, 500L, 10);
        Thread.sleep(50L);
        assertEquals(10, this.read(false, 0L, 10).join());
        assertFalse(this.source.isStalled());
        // Not even the rest of what somebody wants to have is worth waiting for
        assertEquals(20, this.read(false, 80L, 50).join());
        CompletableFuture<Integer> video = this.read(false, 100L, 10);
        while (!this.source.isStalled()) Thread.onSpinWait();
        assertFalse(subtitles.isDone());
        this.bytes.loaded = 505;
        assertEquals(10, video.join());
        assertEquals(5, subtitles.join());
        assertFalse(this.source.isStalled());
        this.bytes.loaded = SIZE;
        assertEquals(-1, this.read(true, SIZE, 10).join());
    }

    @Test
    void waitingReadsEndWhenTheyGetCancelledOrTheSourceGetsClosed() {
        CompletableFuture<Integer> read = this.read(false, 0L, 10);
        this.cancelled = true;
        assertInstanceOf(PacketReader.CancelledException.class, assertThrows(CompletionException.class, read::join).getCause());
        this.cancelled = false;
        CompletableFuture<Integer> other = this.read(true, 0L, 10);
        this.source.close();
        assertInstanceOf(ClosedChannelException.class, assertThrows(CompletionException.class, other::join).getCause());
    }

    private static final class SlowBytes implements ByteSource {

        private volatile int loaded;

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) {
            // Real sources would wait here and keep everybody else from reading
            if ((position < SIZE) && ((position + length) > this.loaded)) throw new AssertionError("Not everything is there");
            return (position >= SIZE) ? -1 : length;
        }

        @Override
        public long size() {
            return SIZE;
        }

        @Override
        public long available(long position) {
            return Math.max(0L, this.loaded - position);
        }

        @Override
        public void close() {
        }

    }

}
