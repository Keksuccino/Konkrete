package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs tasks later, or again and again. Works on the client and on dedicated servers, and never keeps the game from closing.
 *
 * <pre>{@code
 * TaskTimer.CLIENT.runLater(Duration.ofSeconds(3L), this::hideMessage);
 *
 * ScheduledTask pings = TaskTimer.BACKGROUND.runRepeatedly(Duration.ZERO, Duration.ofSeconds(30L), this::pingServers);
 * // Later, when it's not needed anymore
 * pings.cancel();
 * }</pre>
 *
 * <p>A timer only waits, and then gives the task to its executor. So tasks can run everywhere, for example with one of these:</p>
 *
 * <pre>{@code
 * new TaskTimer(ClientExecutor.TICK_END)                    // In the main thread of the client, after a tick
 * new TaskTimer(server::executeIfPossible)                  // In the main thread of a server, until it stops
 * new TaskTimer(DaemonThreads.newPool("MyMod-Decoder", 1))  // In an own thread, never two tasks at once
 * }</pre>
 *
 * <ul>
 *     <li>A repeated task never runs twice at the same time. Turns it misses because the last one took too long, or because the main thread was busy, get skipped instead of piling up.</li>
 *     <li>A repeated task that fails still runs again. Only the first failure in a row gets logged.</li>
 *     <li>No task starts anymore after the client started to close. Tasks that get added after that are cancelled from the beginning.</li>
 *     <li>If the executor rejects a task, the task gets cancelled.</li>
 * </ul>
 *
 * <p>See {@link BackgroundTask} for an overview of all classes for threads.</p>
 */
public final class TaskTimer {

    private static final Clock SYSTEM_CLOCK = new SystemClock(DaemonThreads.newPool("Persephone-TaskTimer", 1));
    private static final ExecutorService BACKGROUND_THREADS = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("Persephone-Task-", 1L).factory());

    /**
     * Runs tasks in background threads. Every run gets its own virtual thread, so tasks can wait for files or the web without blocking others. Work that calculates for a long time or waits in native
     * code needs its own pool instead, see {@link DaemonThreads#newPool}, because virtual threads share a few real ones.
     *
     * <p>When the client closes, running tasks get interrupted, and the game doesn't wait for them. So saving important things at the end belongs into {@link ClientHooks#onShutdown}.</p>
     */
    public static final TaskTimer BACKGROUND = new TaskTimer(BACKGROUND_THREADS);
    /** Runs tasks in the main thread of the client with {@link ClientExecutor#INSTANCE}. Its tasks never run on dedicated servers. */
    public static final TaskTimer CLIENT = new TaskTimer(ClientExecutor.INSTANCE);

    static {
        ClientHooks.onShutdown(BACKGROUND_THREADS::shutdownNow);
    }

    private final Executor executor;
    private final Clock clock;

    /**
     * Timers are cheap, all of them share the same thread for waiting.
     *
     * @param executor Must never run tasks right away like {@code Runnable::run} does, because that would block all timers. It also must not forget tasks, like {@code Minecraft.getInstance()} does
     *                 when the player leaves a world, because repeated tasks only go on after their last run is done.
     */
    public TaskTimer(@NotNull Executor executor) {
        this(executor, SYSTEM_CLOCK);
    }

    TaskTimer(@NotNull Executor executor, @NotNull Clock clock) {
        this.executor = Objects.requireNonNull(executor);
        this.clock = clock;
    }

    /**
     * Runs the task once. Negative delays count as no delay.
     */
    @NotNull
    public ScheduledTask runLater(@NotNull Duration delay, @NotNull Runnable task) {
        return this.start(delay, ScheduledTask.Repeat.NEVER, 0L, toConsumer(task));
    }

    /**
     * Runs the task again and again until it gets cancelled. If a run takes longer than the interval, the next one starts right after it.
     *
     * @param interval The time from the start of one run to the start of the next one. Has to be positive.
     */
    @NotNull
    public ScheduledTask runRepeatedly(@NotNull Duration initialDelay, @NotNull Duration interval, @NotNull Runnable task) {
        return this.runRepeatedly(initialDelay, interval, toConsumer(task));
    }

    /**
     * Like {@link #runRepeatedly(Duration, Duration, Runnable)}, but the task gets its own handle, so it can cancel itself.
     */
    @NotNull
    public ScheduledTask runRepeatedly(@NotNull Duration initialDelay, @NotNull Duration interval, @NotNull Consumer<ScheduledTask> task) {
        return this.start(initialDelay, ScheduledTask.Repeat.WITH_INTERVAL, toPositiveNanos(interval), task);
    }

    /**
     * Like {@link #runRepeatedly(Duration, Duration, Runnable)}, but always waits between two runs, no matter how long they take. Good for asking slow servers.
     *
     * @param pause The time from the end of one run to the start of the next one. Has to be positive.
     */
    @NotNull
    public ScheduledTask runWithPauses(@NotNull Duration initialDelay, @NotNull Duration pause, @NotNull Runnable task) {
        return this.runWithPauses(initialDelay, pause, toConsumer(task));
    }

    /**
     * Like {@link #runWithPauses(Duration, Duration, Runnable)}, but the task gets its own handle, so it can cancel itself.
     */
    @NotNull
    public ScheduledTask runWithPauses(@NotNull Duration initialDelay, @NotNull Duration pause, @NotNull Consumer<ScheduledTask> task) {
        return this.start(initialDelay, ScheduledTask.Repeat.WITH_PAUSE, toPositiveNanos(pause), task);
    }

    @NotNull
    private ScheduledTask start(@NotNull Duration delay, @NotNull ScheduledTask.Repeat repeat, long repeatNanos, @NotNull Consumer<ScheduledTask> action) {
        ScheduledTask task = new ScheduledTask(this.executor, this.clock, repeat, repeatNanos, action);
        task.start(toNanos(delay));
        return task;
    }

    @NotNull
    private static Consumer<ScheduledTask> toConsumer(@NotNull Runnable task) {
        Objects.requireNonNull(task);
        return handle -> task.run();
    }

    /**
     * Unlike {@link Duration#toNanos()}, this also works with extremely long durations.
     */
    private static long toNanos(@NotNull Duration duration) {
        return Math.max(0L, TimeUnit.NANOSECONDS.convert(duration));
    }

    private static long toPositiveNanos(@NotNull Duration duration) {
        long nanos = toNanos(duration);
        if (nanos == 0L) throw new IllegalArgumentException("Repeated tasks need a positive duration: " + duration);
        return nanos;
    }

    /**
     * Only exists as interface so tests don't have to wait.
     */
    interface Clock {

        long nanoTime();

        /**
         * @throws java.util.concurrent.RejectedExecutionException If the clock got stopped.
         */
        @NotNull Future<?> schedule(@NotNull Runnable task, long delayNanos);

    }

    private record SystemClock(@NotNull ScheduledExecutorService thread) implements Clock {

        @Override
        public long nanoTime() {
            return System.nanoTime();
        }

        @Override
        public @NotNull Future<?> schedule(@NotNull Runnable task, long delayNanos) {
            return this.thread.schedule(task, delayNanos, TimeUnit.NANOSECONDS);
        }

    }

}
