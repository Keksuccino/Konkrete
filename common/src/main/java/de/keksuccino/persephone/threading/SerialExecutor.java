package de.keksuccino.persephone.threading;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Runs tasks one after another and in the order they came in, but in the threads of another executor. For tasks that must not overlap or overtake each other, for example so an older state never
 * overwrites a newer one in a file:
 *
 * <pre>{@code
 * private final Executor saver = new SerialExecutor(task -> BackgroundTask.start("MyMod-Saver", Executors.callable(task)));
 *
 * this.saver.execute(() -> this.save(state));
 * }</pre>
 *
 * <p>{@link DaemonThreads#newPool} with one thread does the same with an own thread, which is better for heavy work. See {@link BackgroundTask} for an overview of all classes for threads.</p>
 *
 * <p>Tasks can come from every thread. If one fails, that gets logged, and the next one still runs. If the other executor forgets a task, like {@code Minecraft.getInstance()} does when the player
 * leaves a world, the task runs as soon as a newer one comes in.</p>
 */
public final class SerialExecutor implements Executor {

    private static final Logger LOGGER = LogManager.getLogger();

    private final Executor executor;
    /** Also is the lock for everything here. */
    private final ArrayDeque<NumberedTask> tasks = new ArrayDeque<>();
    private long lastNumber = 0L;
    /** All tasks up to this number are allowed to run now. */
    private long allowedNumber = 0L;
    private boolean running = false;

    /**
     * @param executor Runs the tasks. With {@code Runnable::run}, a task runs in the thread that adds it, before {@link #execute(Runnable)} returns. Only if another task still runs, {@code execute}
     *                 returns right away, and the thread of that task runs the new one after it.
     */
    public SerialExecutor(@NotNull Executor executor) {
        this.executor = Objects.requireNonNull(executor);
    }

    /**
     * Runs the task after all tasks that got added before it.
     *
     * @throws RejectedExecutionException If the other executor doesn't accept tasks anymore.
     */
    @Override
    public void execute(@NotNull Runnable task) {
        Objects.requireNonNull(task);
        NumberedTask numberedTask;
        synchronized (this.tasks) {
            numberedTask = new NumberedTask(++this.lastNumber, task);
            this.tasks.addLast(numberedTask);
        }
        try {
            this.executor.execute(() -> this.runUntil(numberedTask.number));
        } catch (RuntimeException ex) {
            boolean removed;
            synchronized (this.tasks) {
                removed = this.tasks.remove(numberedTask);
            }
            // Otherwise, the turn of a newer task already took care of it
            if (removed) throw ex;
        }
    }

    /**
     * Every task has its own call of this in the other executor, so many tasks can't block it. A call also runs all older tasks that still wait, because the other executor could have forgotten their
     * calls.
     */
    private void runUntil(long number) {
        synchronized (this.tasks) {
            this.allowedNumber = Math.max(this.allowedNumber, number);
            // The other thread, or the task that called this, runs everything that is allowed
            if (this.running) return;
            this.running = true;
        }
        Runnable task;
        while ((task = this.pollTask()) != null) {
            try {
                task.run();
            } catch (Throwable ex) {
                LOGGER.error("[PERSEPHONE] A task failed!", ex);
            }
        }
    }

    /**
     * @return NULL if there is nothing left that is allowed to run now.
     */
    @Nullable
    private Runnable pollTask() {
        synchronized (this.tasks) {
            NumberedTask task = this.tasks.peekFirst();
            if ((task != null) && (task.number <= this.allowedNumber)) return this.tasks.pollFirst().task;
            this.running = false;
            return null;
        }
    }

    /** Never equals another one, because every number only exists once. */
    private record NumberedTask(long number, @NotNull Runnable task) {
    }

}
