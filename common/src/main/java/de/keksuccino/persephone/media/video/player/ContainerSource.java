package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.Demuxers;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * A video file from anywhere. Knows everything that got opened from it, so it can close all of it at once on any thread.
 */
abstract class ContainerSource implements MediaSource {

    private final Set<ByteSource> openSources = new HashSet<>();
    private boolean closed;

    /**
     * Opens the bytes of the video. Gets called several times.
     *
     * @param cancelled See {@link MediaSource#open(BooleanSupplier)}.
     * @param background If the bytes are for something that the video doesn't have to wait for, see {@link MediaSource#isStalled()}. They get read by another thread then.
     */
    @NotNull
    protected abstract ByteSource openBytes(@NotNull BooleanSupplier cancelled, boolean background) throws IOException;

    @Override
    @NotNull
    public Media open(@NotNull BooleanSupplier cancelled) throws IOException {
        return new ContainerMedia(() -> this.track(this.openBytes(cancelled, false)));
    }

    @Override
    @NotNull
    public SubtitleReader openSubtitles(@NotNull TrackInfo track, @NotNull SubtitleOptions options, @NotNull BooleanSupplier cancelled) throws IOException {
        ByteSource bytes = this.track(this.openBytes(cancelled, true));
        return new ContainerSubtitleReader(Demuxers.open(bytes), bytes, track, options);
    }

    @NotNull
    private ByteSource track(@NotNull ByteSource bytes) throws IOException {
        synchronized (this.openSources) {
            if (!this.closed) {
                ByteSource source = new TrackedSource(bytes);
                this.openSources.add(source);
                return source;
            }
        }
        bytes.close();
        throw new ClosedChannelException();
    }

    @Override
    public void close() {
        List<ByteSource> sources;
        synchronized (this.openSources) {
            this.closed = true;
            sources = new ArrayList<>(this.openSources);
            this.openSources.clear();
        }
        for (ByteSource source : sources) {
            try {
                source.close();
            } catch (IOException ignored) {
                // It only got read, so nothing can get lost
            }
        }
    }

    /**
     * Gets forgotten as soon as somebody closes it, because players can change their tracks as often as they want.
     */
    private final class TrackedSource implements ByteSource {

        private final ByteSource bytes;

        private TrackedSource(@NotNull ByteSource bytes) {
            this.bytes = bytes;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            return this.bytes.read(position, target, offset, length);
        }

        @Override
        public long size() throws IOException {
            return this.bytes.size();
        }

        @Override
        public long available(long position) throws IOException {
            return this.bytes.available(position);
        }

        @Override
        public void close() throws IOException {
            synchronized (ContainerSource.this.openSources) {
                ContainerSource.this.openSources.remove(this);
            }
            this.bytes.close();
        }

    }

}
