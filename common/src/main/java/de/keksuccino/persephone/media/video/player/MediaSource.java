package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * Where a {@link PlaybackEngine} gets its video from. Apart from {@link #open(BooleanSupplier)}, all methods can get called by any thread.
 */
interface MediaSource extends Closeable {

    /**
     * Opens the video. Can take long, for example while the start of a web video gets downloaded.
     *
     * @param cancelled Readers that wait for data have to stop waiting and throw a {@link PacketReader.CancelledException} as soon as this returns true. The source can hold its own lock while it
     *                  calls this, so this must never take a lock, otherwise there can be a deadlock. Reading volatile fields is fine.
     */
    @NotNull
    Media open(@NotNull BooleanSupplier cancelled) throws IOException;

    /**
     * Opens a subtitle track of the video, independent of everything else that got opened. Its reader belongs to the thread that calls this.
     *
     * @param track A subtitle track that can get played.
     * @param cancelled See {@link #open(BooleanSupplier)}.
     */
    @NotNull
    SubtitleReader openSubtitles(@NotNull TrackInfo track, @NotNull SubtitleOptions options, @NotNull BooleanSupplier cancelled) throws IOException;

    /**
     * If a reader waits right now for data that isn't there yet, like when a web video plays faster than it gets downloaded. Subtitles don't count, because
     * nothing has to stop for them.<br>
     * Gets called while the engine holds its lock, also by the render thread. So this must never read anything or wait for a download or a slow lock, otherwise the game freezes.
     */
    default boolean isStalled() {
        return false;
    }

    /**
     * Makes readers that wait for data check again if they got cancelled.<br>
     * Gets called while the engine or the {@link SubtitleWorker} holds its lock, also by the render thread. So this must never wait for a download or a slow lock, otherwise the game freezes.
     */
    default void wakeWaitingReaders() {
    }

    /**
     * Closes the source and everything that got opened from it right away, so no file is open anymore after this.
     */
    @Override
    void close();

}
