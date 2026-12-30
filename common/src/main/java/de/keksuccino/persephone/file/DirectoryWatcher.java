package de.keksuccino.persephone.file;

import de.keksuccino.persephone.util.CloseableUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Tells a listener when files in a directory get created, changed or deleted, for example to reload them after the user edited them.
 *
 * <pre>{@code
 * DirectoryWatcher watcher = DirectoryWatcher.start(directory, Duration.ofMillis(200L), ClientExecutor.INSTANCE, paths -> this.reload());
 * // When nobody needs it anymore
 * watcher.close();
 * }</pre>
 *
 * <p><b>Always close it when nobody needs it anymore</b>, otherwise its thread runs until the game exits.</p>
 *
 * <ul>
 *     <li>The listener only learns which paths changed, not what happened to them. So check if they still exist.</li>
 *     <li>Changes arrive with a delay. On macOS, that can be a few seconds, because Java only looks for them every 2 seconds there.</li>
 *     <li>Only watches files and directories that are directly in the directory, not the content of subdirectories.</li>
 *     <li>If the directory itself gets moved, deleted or replaced, it depends on the system if the watcher still works, so start a new one after that.</li>
 *     <li>Leaves out the temporary files that {@link FileUtils} creates while it writes a file.</li>
 * </ul>
 *
 * <p>{@link FileSnapshot} is easier for checking from time to time if a single file changed.</p>
 */
public final class DirectoryWatcher implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    /** The listener gets called after this many quiet periods at the latest, even if files never stop changing. */
    private static final int MAX_QUIET_PERIODS = 10;

    private final Path directory;
    private final WatchService watchService;
    private final long quietPeriodNanos;
    private final Executor executor;
    private final Consumer<Set<Path>> listener;
    private volatile boolean closed = false;
    private volatile boolean stopped = false;

    /**
     * Doesn't start watching yet, {@link #run()} does that.
     *
     * @param watchService The directory has to be registered already. Gets closed together with the watcher.
     */
    DirectoryWatcher(@NotNull Path directory, @NotNull WatchService watchService, @NotNull Duration quietPeriod, @NotNull Executor executor, @NotNull Consumer<Set<Path>> listener) {
        this.directory = directory;
        this.watchService = watchService;
        this.quietPeriodNanos = Math.max(0L, quietPeriod.toNanos());
        this.executor = executor;
        this.listener = listener;
    }

    /**
     * Starts watching a directory. The watcher has to get closed when nobody needs it anymore, otherwise its thread runs until the game exits.
     *
     * @param directory Has to exist.
     * @param quietPeriod How long nothing has to change before the listener gets called. Most programs change a file multiple times while saving it, so without
     *                    this, the listener would get called too often and too early. 200 milliseconds are a good start. If the changes don't stop, the
     *                    listener gets called after ten times this period.
     * @param executor Runs the listener. Use {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} for the main thread, because
     *                 {@code Minecraft.getInstance()} forgets waiting changes when the player leaves a world. {@code Runnable::run} runs the listener in the
     *                 thread of the watcher.
     * @param listener Gets the paths of everything that changed since the last call. All of them start with the given directory, and some may not exist
     *                 anymore. If there were too many changes to keep track of, the set has the path of the directory itself.
     * @throws IOException If the directory doesn't exist or can't get watched.
     */
    @NotNull
    public static DirectoryWatcher start(@NotNull Path directory, @NotNull Duration quietPeriod, @NotNull Executor executor, @NotNull Consumer<Set<Path>> listener) throws IOException {
        WatchService watchService = directory.getFileSystem().newWatchService();
        try {
            directory.register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
        } catch (IOException | RuntimeException ex) {
            CloseableUtils.closeAfterProblem(watchService, ex);
            throw ex;
        }
        DirectoryWatcher watcher = new DirectoryWatcher(directory, watchService, quietPeriod, executor, listener);
        Thread.ofPlatform().daemon().name("Persephone-DirectoryWatcher").start(watcher::run);
        return watcher;
    }

    /**
     * @return FALSE if the watcher doesn't watch anymore, because it got closed or the directory got deleted.
     */
    public boolean isActive() {
        return !this.closed && !this.stopped;
    }

    /**
     * Stops watching. The listener never gets called again after that, except if it is running right now. Can get called from every thread and more than once.
     */
    @Override
    public void close() {
        this.closed = true;
        // Also wakes up the thread of the watcher
        this.closeWatchService();
    }

    private void closeWatchService() {
        try {
            this.watchService.close();
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to stop watching directory: {}", this.directory, ex);
        }
    }

    void run() {
        try {
            boolean watching = true;
            while (watching) {
                Set<Path> changes = new LinkedHashSet<>();
                WatchKey key = this.watchService.take();
                long start = System.nanoTime();
                while (key != null) {
                    watching = this.collectChanges(key, changes);
                    long remaining = (this.quietPeriodNanos * MAX_QUIET_PERIODS) - (System.nanoTime() - start);
                    key = (watching && (remaining > 0L)) ? this.watchService.poll(Math.min(this.quietPeriodNanos, remaining), TimeUnit.NANOSECONDS) : null;
                }
                if (!changes.isEmpty()) this.notifyListener(Collections.unmodifiableSet(changes));
            }
            LOGGER.debug("[PERSEPHONE] Stopped watching a directory that doesn't exist anymore: {}", this.directory);
        } catch (ClosedWatchServiceException | InterruptedException ignored) {
            // The watcher got closed
        } finally {
            // Doesn't count as closed, because the executor may still have to tell the listener about the last changes
            this.stopped = true;
            this.closeWatchService();
        }
    }

    /**
     * @return FALSE if the directory can't get watched anymore, because it doesn't exist anymore.
     */
    private boolean collectChanges(@NotNull WatchKey key, @NotNull Set<Path> changes) {
        for (WatchEvent<?> event : key.pollEvents()) {
            if (event.context() instanceof Path fileName) {
                // Writing a file with FileUtils creates a temporary file next to it, which is nothing the listener should care about
                if (!FilePrimitives.isTempPath(fileName)) changes.add(this.directory.resolve(fileName));
            } else {
                changes.add(this.directory);
            }
        }
        return key.reset();
    }

    private void notifyListener(@NotNull Set<Path> changes) {
        try {
            this.executor.execute(() -> {
                if (this.closed) return;
                try {
                    this.listener.accept(changes);
                } catch (Exception ex) {
                    LOGGER.error("[PERSEPHONE] The listener of a directory watcher failed: {}", this.directory, ex);
                }
            });
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to run the listener of a directory watcher: {}", this.directory, ex);
        }
    }

}
