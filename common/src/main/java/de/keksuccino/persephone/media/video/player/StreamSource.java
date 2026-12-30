package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.TempPath;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.DaemonThreads;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/**
 * A video from a stream, like a web video or a video in a resource pack. The stream gets copied into a temporary file in the background, because playing a video needs access
 * to any position. The video can already play while that still goes on, and readers wait for the parts that aren't there yet.<br><br>
 *
 * The file gets deleted when the source gets closed. On Linux and macOS its name disappears right after opening it, and Windows also deletes it when the game crashes.
 */
final class StreamSource extends ContainerSource {

    private static final int COPY_BUFFER_SIZE = 64 * 1024;
    private static final int READ_BUFFER_SIZE = 32 * 1024;
    /**
     * When a download is too slow, playback waits until there is a bit more, so it doesn't stop again right away. This counts for the start too, except for the very first bytes: the reader is only one or two seconds ahead of
     * the picture, so it would get to the end of the loaded part right after the start, and the video would stop there.
     */
    private static final int REBUFFER_SIZE = 1024 * 1024;
    /**
     * How much always has to stay free on the drive when a video can have any size, so the game and the system keep working. Web videos can be huge, and a stream doesn't even need to have an end.
     */
    static final long RESERVED_SPACE = 2048L * 1024L * 1024L;
    /** The free space gets checked again each time this much got loaded, because other programs use the drive too. */
    private static final long SPACE_CHECK_INTERVAL = 16L * 1024L * 1024L;

    private final StreamOpener opener;
    private final Path directory;
    private final boolean closeWhileReading;
    private final long reservedSpace;
    private final FreeSpace freeSpace;
    /** Up to where in the video the drive has enough space for sure. Only for the thread that copies the stream. */
    private long checkedEnd;

    // Guarded by this object
    private boolean started;
    @Nullable
    private FileChannel file;
    @Nullable
    private InputStream stream;
    private long copied;
    private boolean complete;
    @Nullable
    private IOException problem;
    private boolean closed;
    /** Without the ones in the background. */
    private int waitingReaders;

    /**
     * @param opener Gets called in the background.
     * @param directory Where the temporary file goes. Gets created if it doesn't exist.
     * @param closeWhileReading If the stream allows to get closed while another thread waits for its next bytes. Otherwise, it gets closed after the next bytes arrived.
     * @param reservedSpace Loading stops with a {@link DriveFullException} before the drive has less free space than this, in bytes.
     */
    StreamSource(@NotNull StreamOpener opener, @NotNull Path directory, boolean closeWhileReading, long reservedSpace) {
        this(opener, directory, closeWhileReading, reservedSpace, FileUtils::getUsableSpace);
    }

    StreamSource(@NotNull StreamOpener opener, @NotNull Path directory, boolean closeWhileReading, long reservedSpace, @NotNull FreeSpace freeSpace) {
        this.opener = opener;
        this.directory = directory;
        this.closeWhileReading = closeWhileReading;
        this.reservedSpace = reservedSpace;
        this.freeSpace = freeSpace;
    }

    @Override
    @NotNull
    protected synchronized ByteSource openBytes(@NotNull BooleanSupplier cancelled, boolean background) throws ClosedChannelException {
        if (this.closed) throw new ClosedChannelException();
        if (!this.started) DaemonThreads.start("Persephone-VideoStreamLoader", this::copy);
        this.started = true;
        return new Reader(cancelled, background);
    }

    private void copy() {
        try (InputStream in = this.opener.open()) {
            FileChannel file = TempPath.openChannel(this.directory, "video_");
            synchronized (this) {
                this.file = file;
                this.stream = in;
                if (this.closed) {
                    // Closing the source didn't see the file yet
                    file.close();
                    return;
                }
            }
            byte[] buffer = new byte[COPY_BUFFER_SIZE];
            long position = 0L;
            int count;
            while ((count = in.read(buffer)) >= 0) {
                this.requireSpace(position, count);
                ByteBuffer bytes = ByteBuffer.wrap(buffer, 0, count);
                while (bytes.hasRemaining()) position += file.write(bytes, position);
                synchronized (this) {
                    if (this.closed) return;
                    this.copied = position;
                    this.notifyAll();
                }
            }
            synchronized (this) {
                this.complete = true;
                this.notifyAll();
            }
        } catch (Throwable ex) {
            // No matter what went wrong, the readers must not wait forever
            synchronized (this) {
                this.problem = new LoadingException(ex);
                this.notifyAll();
            }
        } finally {
            synchronized (this) {
                this.stream = null;
            }
        }
    }

    private void requireSpace(long position, int count) throws DriveFullException {
        if ((position + count) <= this.checkedEnd) return;
        long freeSpace;
        try {
            freeSpace = this.freeSpace.get(this.directory);
        } catch (IOException ex) {
            // Not every drive can tell how much space it has. If it's really full, writing to it fails on its own
            freeSpace = Long.MAX_VALUE;
        }
        long available = Math.min(freeSpace - this.reservedSpace, SPACE_CHECK_INTERVAL);
        if (available < count) throw new DriveFullException(this.directory, freeSpace, this.reservedSpace);
        this.checkedEnd = position + available;
    }

    @Override
    public synchronized boolean isStalled() {
        return this.waitingReaders > 0;
    }

    @Override
    public synchronized void wakeWaitingReaders() {
        this.notifyAll();
    }

    /**
     * The render thread calls this, so it only wakes up the readers. Deleting the file of a video that is completely loaded can take longer than a whole frame, and closing a connection can wait too, so that happens in the background.
     */
    @Override
    public void close() {
        FileChannel file;
        InputStream stream;
        boolean opened;
        synchronized (this) {
            if (this.closed) return;
            this.closed = true;
            opened = this.started;
            file = this.file;
            stream = this.closeWhileReading ? this.stream : null;
            this.notifyAll();
        }
        super.close();
        BackgroundTask.start("Persephone-VideoStreamCloser", () -> {
            try (file; stream) {
                if (!opened) this.opener.discard();
            } catch (IOException ignored) {
                // Nobody needs the file or the rest of the stream anymore
            }
            return null;
        });
    }

    /**
     * Waits until there is something to read at the position.
     *
     * @return How many bytes are there, or 0 at the end of the video.
     */
    private synchronized long awaitBytes(long position, @NotNull BooleanSupplier cancelled, boolean background) throws IOException {
        long required = position + 1L;
        while (true) {
            if (this.closed) throw new ClosedChannelException();
            if (this.copied >= required) return this.copied - position;
            if (this.complete) return Math.max(0L, this.copied - position);
            if (this.problem != null) {
                // The part that is there still plays, also if it's less than what this waited for
                if (this.copied > position) return this.copied - position;
                throw this.problem;
            }
            if (cancelled.getAsBoolean()) throw new PacketReader.CancelledException("Waiting for more of the video got cancelled");
            // There is nothing to keep playing while the first bytes get loaded, so there is no reason to wait for more than needed then
            if ((position > 0L) && !background) required = position + REBUFFER_SIZE;
            if (!background) this.waitingReaders++;
            try {
                this.wait();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new PacketReader.CancelledException("Waiting for more of the video got interrupted");
            } finally {
                if (!background) this.waitingReaders--;
            }
        }
    }

    /**
     * Opens the stream that contains the video.
     */
    @FunctionalInterface
    interface StreamOpener {

        @NotNull
        InputStream open() throws IOException;

        /**
         * Gets called instead of {@link #open()} if the video gets closed before anything of it got read.
         */
        default void discard() throws IOException {
        }

    }

    /**
     * For a stream that is open already, so it has to get closed even if nobody reads it.
     */
    record OpenStream(@NotNull InputStream stream) implements StreamOpener {

        @Override
        @NotNull
        public InputStream open() {
            return this.stream;
        }

        @Override
        public void discard() throws IOException {
            this.stream.close();
        }

    }

    /**
     * Tells how many bytes can still get written to the drive of a directory.
     */
    @FunctionalInterface
    interface FreeSpace {

        long get(@NotNull Path directory) throws IOException;

    }

    /**
     * The drive doesn't have enough space for the rest of the video.
     */
    @SuppressWarnings("serial")
    static final class DriveFullException extends IOException {

        DriveFullException(@NotNull Path directory, long freeSpace, long reservedSpace) {
            super("Not enough space for the video. The drive has " + FileUtils.formatSize(freeSpace) + " left, and " + FileUtils.formatSize(reservedSpace) + " have to stay free: " + directory);
        }

    }

    /**
     * The stream couldn't get opened or stopped before its end.
     */
    @SuppressWarnings("serial")
    static final class LoadingException extends IOException {

        LoadingException(@NotNull Throwable cause) {
            super("Failed to load the video", cause);
        }

    }

    /**
     * Reads the part of the file that is there already, with its own read ahead buffer.
     */
    private final class Reader implements ByteSource {

        private final BooleanSupplier cancelled;
        private final boolean background;
        private final byte[] buffer = new byte[READ_BUFFER_SIZE];
        private long bufferPosition;
        private int bufferedBytes;

        private Reader(@NotNull BooleanSupplier cancelled, boolean background) {
            this.cancelled = cancelled;
            this.background = background;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            if (length == 0) return 0;
            long bufferOffset = position - this.bufferPosition;
            if ((bufferOffset < 0L) || (bufferOffset >= this.bufferedBytes)) {
                long available = StreamSource.this.awaitBytes(position, this.cancelled, this.background);
                if (available == 0L) return -1;
                if (length >= READ_BUFFER_SIZE) return StreamSource.this.file.read(ByteBuffer.wrap(target, offset, (int) Math.min(available, Math.min(length, COPY_BUFFER_SIZE))), position);
                this.bufferedBytes = 0;
                int count = StreamSource.this.file.read(ByteBuffer.wrap(this.buffer, 0, (int) Math.min(available, READ_BUFFER_SIZE)), position);
                if (count <= 0) return -1;
                this.bufferPosition = position;
                this.bufferedBytes = count;
                bufferOffset = 0L;
            }
            int count = Math.min(length, this.bufferedBytes - (int) bufferOffset);
            System.arraycopy(this.buffer, (int) bufferOffset, target, offset, count);
            return count;
        }

        @Override
        public long size() {
            synchronized (StreamSource.this) {
                return StreamSource.this.complete ? StreamSource.this.copied : -1L;
            }
        }

        @Override
        public long available(long position) {
            synchronized (StreamSource.this) {
                return StreamSource.this.complete ? Long.MAX_VALUE : Math.max(0L, StreamSource.this.copied - position);
            }
        }

        @Override
        public void close() {
        }

    }

}
