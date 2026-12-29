package de.keksuccino.persephone.rendering.font;

import com.google.common.util.concurrent.Uninterruptibles;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.threading.DaemonThreads;
import net.minecraft.server.packs.resources.IoSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Loads a {@link FontFile}, and shares it between all fonts that use the same object, because some files need a lot of memory. Everything besides reading the file happens in the main thread.
 *
 * <p>Every font has to call {@link #acquire()} before it uses this, and {@link #release()} afterwards. The file gets freed together with its last font, so it gets read again when resources reload.</p>
 */
final class FaceLoader {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Only one thread, because reading multiple big files at the same time would need a lot of memory. It ends when there is nothing to do anymore. */
    private static final Executor EXECUTOR = new ThreadPoolExecutor(0, 1, 5L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), DaemonThreads.factory("Persephone-FontLoader"));

    private final String name;
    private final IoSupplier<InputStream> opener;
    private int fonts;
    @Nullable
    private FutureTask<LoadedFace> loading;
    @Nullable
    private LoadedFace face;
    private boolean failed;

    FaceLoader(@NotNull String name, @NotNull IoSupplier<InputStream> opener) {
        this.name = name;
        this.opener = opener;
    }

    void acquire() {
        this.fonts++;
    }

    void release() {
        if (--this.fonts > 0) return;
        this.loading = null;
        this.face = null;
        this.failed = false;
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
        EXECUTOR.execute(this.loading);
    }

    /**
     * Starts to load the file if that didn't happen yet.
     *
     * @return if the file still loads in the background
     */
    boolean isPending() {
        if ((this.face != null) || this.failed) return false;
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
            LOGGER.error("[PERSEPHONE] Failed to load a font file: {}", this.name, ex.getCause());
            this.failed = true;
        }
        this.loading = null;
        return this.face;
    }

    @NotNull
    private LoadedFace read() throws IOException {
        try (InputStream in = this.opener.get()) {
            return LoadedFace.read(in.readAllBytes());
        }
    }

    void cleanUp() {
        if (this.face != null) this.face.clearDecodedBitmaps();
    }

}
