package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates threads that never keep the game from closing. They get numbered names, and log exceptions that nobody caught.
 */
public final class DaemonThreads {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger();

    private DaemonThreads() {
    }

    /**
     * @param name should start with the name of the mod and say what the thread does, like {@code MyMod-ImageDecoder}
     */
    @NotNull
    public static Thread start(@NotNull String name, @NotNull Runnable task) {
        Thread thread = create(name, THREAD_COUNTER, task);
        thread.start();
        return thread;
    }

    @NotNull
    public static ThreadFactory factory(@NotNull String name) {
        Objects.requireNonNull(name);
        AtomicInteger counter = new AtomicInteger();
        return task -> create(name, counter, task);
    }

    /**
     * A pool for heavy or endless work, and for everything that must not run at the same time (with one thread). For delayed and repeated tasks, it's best to use it with a {@link TaskTimer}, because
     * the scheduling methods of the pool itself never run a repeated task again after it failed.
     *
     * <p>The pool gets shut down when the client closes, which also interrupts its running tasks. Actions that got registered with {@link ClientHooks#onShutdown} after creating the pool run before that,
     * so they can still use it. Pools that aren't needed that long have to get shut down by their owner. All exceptions get logged, also the ones that are available through a future.</p>
     */
    @NotNull
    public static ScheduledExecutorService newPool(@NotNull String name, int threads) {
        return new DaemonThreadPool(name, threads);
    }

    @NotNull
    private static Thread create(@NotNull String name, @NotNull AtomicInteger counter, @NotNull Runnable task) {
        Thread thread = new Thread(Objects.requireNonNull(task), Objects.requireNonNull(name) + "-" + counter.incrementAndGet());
        thread.setDaemon(true);
        thread.setUncaughtExceptionHandler((failedThread, throwable) -> LOGGER.error("[PERSEPHONE] The thread '{}' failed!", failedThread.getName(), throwable));
        return thread;
    }

}
