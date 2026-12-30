package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ByteSource;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads from a stream that only gives as much as the test allows, like a slow download.
 */
@Timeout(20)
class StreamSourceTest {

    private static final int BLOCK = 50_000;
    private static final int SIZE = 100 * BLOCK;

    @TempDir
    Path directory;

    private final Semaphore allowedBlocks = new Semaphore(0);
    private volatile boolean cancelled;
    private volatile boolean broken;
    private volatile boolean streamClosed;
    private StreamSource source;
    private ByteSource reader;

    @BeforeEach
    void openSource() throws IOException {
        this.source = new StreamSource(SlowStream::new, this.directory, true, 0L);
        this.reader = this.source.openBytes(() -> this.cancelled, false);
    }

    @AfterEach
    void closeSource() throws IOException {
        this.source.close();
        this.allowedBlocks.release(1000);
        awaitTrue(() -> this.streamClosed);
        // The copying thread closes the file itself if it was busy with it
        awaitTrue(() -> {
            try (Stream<Path> files = Files.list(this.directory)) {
                return files.findAny().isEmpty();
            } catch (IOException ex) {
                throw new AssertionError(ex);
            }
        });
    }

    @Test
    void readsWhatIsThereWhileTheRestStillGetsLoaded() throws IOException {
        this.allowedBlocks.release(10);
        // The first bytes don't wait for more than needed
        this.check(0, 1000);
        awaitTrue(() -> this.available(0) == (10 * BLOCK));
        this.check(123_456, 100_000);
        assertEquals(BLOCK, this.available(9 * BLOCK));
        assertEquals(0L, this.available(20 * BLOCK));
        assertEquals(-1L, this.reader.size());
        this.allowedBlocks.release(1000);
        this.check(SIZE - 70_000, 70_000);
        awaitTrue(() -> this.available(0) == Long.MAX_VALUE);
        assertEquals(SIZE, this.reader.size());
        assertEquals(-1, this.reader.read(SIZE, new byte[10], 0, 10));
        // Another reader has its own position
        ByteSource second = this.source.openBytes(() -> false, false);
        byte[] target = new byte[10];
        assertEquals(10, second.read(5L, target, 0, 10));
        assertEquals(getByte(5L), target[0]);
        this.check(0, SIZE);
    }

    @Test
    void waitsForABitMoreThanNeededAfterTheDownloadWasTooSlow() {
        this.allowedBlocks.release(1);
        CompletableFuture<Integer> read = CompletableFuture.supplyAsync(() -> this.read(BLOCK, 10));
        awaitTrue(this.source::isStalled);
        this.allowedBlocks.release(1);
        awaitTrue(() -> this.available(0) == (2 * BLOCK));
        assertTrue(this.source.isStalled());
        assertFalse(read.isDone());
        this.allowedBlocks.release(25);
        assertEquals(10, read.join());
        assertFalse(this.source.isStalled());
    }

    @Test
    void waitingReadsCanGetCancelledAndTriedAgain() throws IOException {
        this.allowedBlocks.release(1);
        awaitTrue(() -> this.available(0) == BLOCK);
        CompletableFuture<Integer> read = CompletableFuture.supplyAsync(() -> this.read(2 * BLOCK, 10));
        awaitTrue(this.source::isStalled);
        this.cancelled = true;
        this.source.wakeWaitingReaders();
        assertInstanceOf(PacketReader.CancelledException.class, assertThrows(CompletionException.class, read::join).getCause());
        // What is there can still get read
        this.check(100, 10);
        this.cancelled = false;
        this.allowedBlocks.release(1000);
        this.check(2 * BLOCK, 10);
    }

    @Test
    void readersInTheBackgroundNeverStopTheVideo() throws IOException {
        ByteSource background = this.source.openBytes(() -> this.cancelled, true);
        this.allowedBlocks.release(1);
        CompletableFuture<Integer> read = CompletableFuture.supplyAsync(() -> {
            try {
                return background.read(BLOCK, new byte[10], 0, 10);
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
        });
        awaitTrue(() -> this.available(0) == BLOCK);
        assertFalse(this.source.isStalled());
        assertFalse(read.isDone());
        // They also don't wait for more than they need
        this.allowedBlocks.release(1);
        assertEquals(10, read.join());
    }

    @Test
    void closingEndsWaitingReads() {
        this.allowedBlocks.release(1);
        CompletableFuture<Integer> read = CompletableFuture.supplyAsync(() -> this.read(2 * BLOCK, 10));
        awaitTrue(this.source::isStalled);
        this.source.close();
        assertInstanceOf(ClosedChannelException.class, assertThrows(CompletionException.class, read::join).getCause());
    }

    @Test
    void whatGotLoadedBeforeAnErrorStaysReadable() throws IOException {
        this.allowedBlocks.release(3);
        awaitTrue(() -> this.available(0) == (3 * BLOCK));
        this.broken = true;
        this.allowedBlocks.release(1);
        assertThrows(StreamSource.LoadingException.class, () -> this.reader.read(3 * BLOCK, new byte[10], 0, 10));
        this.check(0, 3 * BLOCK);
    }

    /**
     * The reader waits for more than it needs because the download is slow, and then the download breaks before all of that is there.
     */
    @Test
    void anErrorDoesNotTakeAwayWhatAReaderWaitsFor() throws IOException {
        this.allowedBlocks.release(1);
        CompletableFuture<Integer> read = CompletableFuture.supplyAsync(() -> this.read(BLOCK, 10));
        awaitTrue(this.source::isStalled);
        this.allowedBlocks.release(1);
        awaitTrue(() -> this.available(0) == (2 * BLOCK));
        this.broken = true;
        this.allowedBlocks.release(1);
        assertEquals(10, read.join());
        this.check(BLOCK, BLOCK);
        assertThrows(StreamSource.LoadingException.class, () -> this.reader.read(2 * BLOCK, new byte[10], 0, 10));
    }

    /**
     * The render thread closes players. Deleting a large file or closing a connection can take longer than a frame.
     */
    @Test
    void anotherThreadDeletesTheFileAndClosesTheStream() {
        AtomicReference<Thread> closer = new AtomicReference<>();
        StreamSource unused = new StreamSource(new StreamSource.OpenStream(new ByteArrayInputStream(new byte[0]) {
            @Override
            public void close() {
                closer.set(Thread.currentThread());
            }
        }), this.directory, false, 0L);
        unused.close();
        awaitTrue(() -> closer.get() != null);
        assertNotSame(Thread.currentThread(), closer.get());
    }

    @Test
    void openStreamsGetClosedEvenIfNobodyReadsThem() throws IOException {
        AtomicInteger closed = new AtomicInteger();
        InputStream stream = new ByteArrayInputStream(new byte[0]) {
            @Override
            public void close() {
                closed.incrementAndGet();
            }
        };
        StreamSource unused = new StreamSource(new StreamSource.OpenStream(stream), this.directory, false, 0L);
        unused.close();
        unused.close();
        awaitTrue(() -> closed.get() > 0);
        assertEquals(1, closed.get());
        assertThrows(ClosedChannelException.class, () -> unused.openBytes(() -> false, false));
    }

    @Test
    void closingWhileTheStreamStillGetsOpenedStopsIt() throws IOException {
        CompletableFuture<InputStream> opening = new CompletableFuture<>();
        AtomicInteger reads = new AtomicInteger();
        CompletableFuture<Void> closed = new CompletableFuture<>();
        StreamSource slow = new StreamSource(opening::join, this.directory, true, 0L);
        slow.openBytes(() -> false, false);
        slow.close();
        opening.complete(new InputStream() {
            @Override
            public int read() {
                return reads.incrementAndGet();
            }

            @Override
            public void close() {
                closed.complete(null);
            }
        });
        closed.join();
        assertEquals(0, reads.get());
    }

    @Test
    void errorsWhileLoadingEndWaitingReads() throws IOException {
        StreamSource failing = new StreamSource(() -> {
            throw new OutOfMemoryError("test");
        }, this.directory, false, 0L);
        ByteSource bytes = failing.openBytes(() -> false, false);
        assertThrows(StreamSource.LoadingException.class, () -> bytes.read(0, new byte[10], 0, 10));
        failing.close();
    }

    /**
     * The stream never ends, and another program uses some of the space too.
     */
    @Test
    void stopsBeforeTheDriveGetsTooFull() throws IOException {
        long reserved = 1_000_000L;
        long space = 40L * 1024L * 1024L;
        AtomicLong loaded = new AtomicLong();
        AtomicLong usedByOthers = new AtomicLong();
        StreamSource endless = new StreamSource(() -> new EndlessStream(loaded), this.directory, false, reserved, directory -> {
            // The first piece is loaded, but not written yet
            if (loaded.get() > EndlessStream.PIECE) usedByOthers.set(10L * 1024L * 1024L);
            return reserved + space - usedByOthers.get() - (loaded.get() - EndlessStream.PIECE);
        });
        ByteSource bytes = endless.openBytes(() -> false, false);
        IOException problem = assertThrows(StreamSource.LoadingException.class, () -> bytes.read(space, new byte[10], 0, 10));
        assertInstanceOf(StreamSource.DriveFullException.class, problem.getCause());
        assertEquals("persephone.video_player.error.drive_full", assertInstanceOf(TranslatableContents.class, VideoErrorMessages.get(problem).getContents()).getKey());
        // Everything up to there can still get played
        assertEquals(space - usedByOthers.get(), bytes.available(0L));
        assertEquals(10, bytes.read(1000L, new byte[10], 0, 10));
        endless.close();
    }

    @Test
    void asksTheRealDriveForItsSpace() throws IOException {
        StreamSource tooBig = new StreamSource(() -> new ByteArrayInputStream(new byte[100]), this.directory, false, Long.MAX_VALUE / 2L);
        ByteSource bytes = tooBig.openBytes(() -> false, false);
        assertInstanceOf(StreamSource.DriveFullException.class, assertThrows(StreamSource.LoadingException.class, () -> bytes.read(0L, new byte[10], 0, 10)).getCause());
        tooBig.close();
    }

    @Test
    void drivesThatCantTellTheirSpaceStillWork() throws IOException {
        StreamSource unknown = new StreamSource(() -> new ByteArrayInputStream(new byte[100]), this.directory, false, StreamSource.RESERVED_SPACE, directory -> {
            throw new IOException("test");
        });
        ByteSource bytes = unknown.openBytes(() -> false, false);
        assertEquals(10, bytes.read(90L, new byte[10], 0, 10));
        unknown.close();
    }

    private long available(long position) {
        try {
            return this.reader.available(position);
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private int read(long position, int length) {
        try {
            return this.reader.read(position, new byte[length], 0, length);
        } catch (IOException ex) {
            throw new CompletionException(ex);
        }
    }

    private void check(long position, int length) throws IOException {
        byte[] target = new byte[length];
        int total = 0;
        while (total < length) {
            int count = this.reader.read(position + total, target, total, length - total);
            assertTrue(count > 0);
            total += count;
        }
        for (int i = 0; i < length; i++) {
            if (target[i] != getByte(position + i)) assertEquals(getByte(position + i), target[i], "Byte " + (position + i));
        }
    }

    private static byte getByte(long position) {
        return (byte) ((position * 31L) + (position >> 10));
    }

    private static void awaitTrue(@NotNull BooleanSupplier condition) {
        while (!condition.getAsBoolean()) Thread.yield();
    }

    private static final class EndlessStream extends InputStream {

        private static final int PIECE = 64 * 1024;

        private final AtomicLong loaded;

        private EndlessStream(@NotNull AtomicLong loaded) {
            this.loaded = loaded;
        }

        @Override
        public int read() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int read(byte @NotNull [] target, int offset, int length) {
            assertEquals(PIECE, length);
            this.loaded.addAndGet(length);
            return length;
        }

    }

    private final class SlowStream extends InputStream {

        private int position;

        @Override
        public int read() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int read(byte @NotNull [] target, int offset, int length) throws IOException {
            if ((this.position % BLOCK) == 0) StreamSourceTest.this.allowedBlocks.acquireUninterruptibly();
            if (StreamSourceTest.this.broken) throw new IOException("test");
            if (this.position == SIZE) return -1;
            int count = Math.min(length, BLOCK - (this.position % BLOCK));
            for (int i = 0; i < count; i++) target[offset + i] = getByte(this.position++);
            return count;
        }

        @Override
        public void close() {
            StreamSourceTest.this.streamClosed = true;
        }

    }

}
