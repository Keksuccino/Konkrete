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
 * Creates normal threads for heavy or endless work, like decoding images, waiting in native code, or everything that runs for as long as something exists. They never keep the game from closing.
 *
 * <p>Work that only waits for files or the web is better in a {@link BackgroundTask}, which also can return a result and get cancelled. That class has an overview of all classes for threads.</p>
 *
 * <p>All threads have a normal priority, no matter who starts them, and a number at the end of their name, like {@code MyMod-ImageDecoder-3}. They log exceptions that nobody caught. When the game closes, nothing waits for them, they just end
 * somewhere in the middle of their work. Only the ones of {@link #newPool} get interrupted before that.</p>
 */
public final class DaemonThreads {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger();

    private DaemonThreads() {
    }

    /**
     * Starts a new thread right away. It ends when the task is done or throws an exception, which gets logged.
     *
     * @param name Should start with the name of the mod and say what the thread does, like {@code MyMod-ImageDecoder}. Gets a number at the end.
     */
    @NotNull
    public static Thread start(@NotNull String name, @NotNull Runnable task) {
        Thread thread = create(name, THREAD_COUNTER, task);
        thread.start();
        return thread;
    }

    /**
     * Creates the threads for executors and libraries that manage them by themselves, like {@code new ThreadPoolExecutor(..., DaemonThreads.factory("MyMod-Fonts"))}. The owner of such an executor has
     * to shut it down. For a simple pool, use {@link #newPool}, which gets shut down on its own.
     *
     * @param name Should start with the name of the mod and say what the threads do. Every thread gets a number at the end.
     */
    @NotNull
    public static ThreadFactory factory(@NotNull String name) {
        Objects.requireNonNull(name);
        AtomicInteger counter = new AtomicInteger();
        return task -> create(name, counter, task);
    }

    /**
     * Creates a pool for heavy or endless work, and for everything that must not run at the same time (with one thread). For delayed and repeated tasks, it's best to use it with a {@link TaskTimer},
     * because the scheduling methods of the pool itself never run a repeated task again after it failed.
     *
     * <p>The pool gets shut down when the client closes, which also interrupts its running tasks. Actions that got registered with {@link ClientHooks#onShutdown} after creating the pool run before
     * that, so they can still use it. Pools that aren't needed that long have to get shut down by their owner. All exceptions get logged, also the ones that are available through a future.</p>
     *
     * @param name Should start with the name of the mod and say what the threads do. Every thread gets a number at the end.
     * @param threads How many tasks can run at the same time. All others wait.
     */
    @NotNull
    public static ScheduledExecutorService newPool(@NotNull String name, int threads) {
        return new DaemonThreadPool(name, threads);
    }

    @NotNull
    private static Thread create(@NotNull String name, @NotNull AtomicInteger counter, @NotNull Runnable task) {
        Thread thread = new Thread(Objects.requireNonNull(task), Objects.requireNonNull(name) + "-" + counter.incrementAndGet());
        thread.setDaemon(true);
        // Otherwise it would get the priority of the current thread. The render thread has the highest one, so everything that starts there would slow down the game on Windows
        thread.setPriority(Thread.NORM_PRIORITY);
        thread.setUncaughtExceptionHandler((failedThread, throwable) -> LOGGER.error("[PERSEPHONE] The thread '{}' failed!", failedThread.getName(), throwable));
        return thread;
    }

}
