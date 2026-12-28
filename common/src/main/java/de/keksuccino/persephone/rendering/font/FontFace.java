package de.keksuccino.persephone.rendering.font;

import com.google.common.util.concurrent.Uninterruptibles;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.threading.DaemonThreads;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One file of a loaded {@link SmoothFont}, which only gets read when some text needs it.
 */
final class FontFace {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Only one thread, because reading multiple big files at the same time would need a lot of memory. It ends when there is nothing to do anymore. */
    private static final Executor LOADER = new ThreadPoolExecutor(0, 1, 5L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), DaemonThreads.factory("Persephone-FontLoader"));

    private final FontFile file;
    private final boolean emoji;
    private final int variant;
    /** If text rather waits for the file than showing empty space until it is loaded. */
    private boolean awaited;
    @Nullable
    private FutureTask<LoadedFace> loading;
    @Nullable
    private LoadedFace face;
    private boolean failed;

    /**
     * @param variant the version of the font the file already has, so it doesn't have to get made bold or italic anymore
     */
    FontFace(@NotNull FontFile file, boolean emoji, int variant) {
        this.file = file;
        this.emoji = emoji;
        this.variant = variant;
    }

    @NotNull
    FontFile file() {
        return this.file;
    }

    boolean isEmoji() {
        return this.emoji;
    }

    int variant() {
        return this.variant;
    }

    boolean isAwaited() {
        return this.awaited;
    }

    void setAwaited(boolean awaited) {
        this.awaited = awaited;
    }

    /**
     * Starts to load the file in the background. All text gets laid out again when that is done, because some of it could wait for the file.
     */
    void preload() {
        if ((this.face != null) || this.failed || (this.loading != null)) return;
        this.loading = new FutureTask<>(this::read) {

            @Override
            protected void done() {
                ClientExecutor.INSTANCE.execute(FontLifecycle::invalidateLayouts);
            }

        };
        LOADER.execute(this.loading);
    }

    /**
     * Starts to load the file if that didn't happen yet.
     *
     * @return if the file still loads in the background, and text doesn't wait for it
     */
    boolean isPending() {
        if (this.awaited || (this.face != null) || this.failed) return false;
        this.preload();
        return (this.loading != null) && !this.loading.isDone();
    }

    /**
     * Waits until the file is loaded.
     *
     * @return NULL if the file can't get loaded
     */
    @Nullable
    LoadedFace get() {
        if ((this.face != null) || this.failed) return this.face;
        FutureTask<LoadedFace> task = (this.loading != null) ? this.loading : new FutureTask<>(this::read);
        // Does nothing if the background thread already started. Otherwise, waiting for all files in front of this one would take much longer.
        task.run();
        try {
            this.face = Uninterruptibles.getUninterruptibly(task);
        } catch (ExecutionException ex) {
            LOGGER.error("[PERSEPHONE] Failed to load a font file: {}", this.file, ex.getCause());
            this.failed = true;
        }
        this.loading = null;
        return this.face;
    }

    @NotNull
    private LoadedFace read() throws IOException {
        return LoadedFace.read(this.file.read());
    }

    void cleanUp() {
        if (this.face != null) this.face.clearDecodedBitmaps();
    }

}
