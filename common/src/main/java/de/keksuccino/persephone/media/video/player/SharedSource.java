package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ByteSource;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * A video from a {@link ByteSource} that already exists. All readers of the player share it, and it gets closed together with the player.<br>
 * Subtitles get read by another thread than the rest, and most sources only allow one at a time. So whoever wants to read something that isn't there yet waits here and not inside of the source, where it would stop the others too.
 */
final class SharedSource extends ContainerSource {

    /** Sources don't tell when they have more, so waiting readers ask again and again. */
    private static final long POLL_MILLIS = 20L;

    /** Also the lock that a reader needs. It can be held for long if the source waits for something itself, so the render thread must never touch it. */
    private final ByteSource bytes;
    /** Without the ones in the background. */
    private final AtomicInteger waitingReaders = new AtomicInteger();
    private volatile boolean closed;

    SharedSource(@NotNull ByteSource bytes) {
        this.bytes = bytes;
    }

    @Override
    @NotNull
    protected ByteSource openBytes(@NotNull BooleanSupplier cancelled, boolean background) {
        return new View(cancelled, background);
    }

    @Override
    public boolean isStalled() {
        return this.waitingReaders.get() > 0;
    }

    @Override
    public void close() {
        this.closed = true;
        super.close();
        try {
            this.bytes.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

    /**
     * Closing one reader must not close the bytes for the others.
     */
    private final class View implements ByteSource {

        private final BooleanSupplier cancelled;
        private final boolean background;

        private View(@NotNull BooleanSupplier cancelled, boolean background) {
            this.cancelled = cancelled;
            this.background = background;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            ByteSource bytes = SharedSource.this.bytes;
            synchronized (bytes) {
                long available = bytes.available(position);
                if (available <= 0L) available = this.await(position);
                // Not more than what is there, because the source could wait until it has everything
                return bytes.read(position, target, offset, (int) Math.min(length, available));
            }
        }

        /**
         * Lets others read until there is something at the position or the video ends there.
         */
        private long await(long position) throws IOException {
            ByteSource bytes = SharedSource.this.bytes;
            if (!this.background) SharedSource.this.waitingReaders.incrementAndGet();
            try {
                while (true) {
                    long available = bytes.available(position);
                    if (available > 0L) return available;
                    long size = bytes.size();
                    if ((size >= 0L) && (position >= size)) return Long.MAX_VALUE;
                    if (SharedSource.this.closed) throw new ClosedChannelException();
                    if (this.cancelled.getAsBoolean()) throw new PacketReader.CancelledException("Waiting for more of the video got cancelled");
                    bytes.wait(POLL_MILLIS);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new PacketReader.CancelledException("Waiting for more of the video got interrupted");
            } finally {
                if (!this.background) SharedSource.this.waitingReaders.decrementAndGet();
            }
        }

        @Override
        public long size() throws IOException {
            synchronized (SharedSource.this.bytes) {
                return SharedSource.this.bytes.size();
            }
        }

        @Override
        public long available(long position) throws IOException {
            synchronized (SharedSource.this.bytes) {
                return SharedSource.this.bytes.available(position);
            }
        }

        @Override
        public void close() {
        }

    }

}
