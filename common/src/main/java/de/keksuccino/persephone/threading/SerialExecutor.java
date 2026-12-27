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
 * Runs tasks with another executor, but always one after another and in the order they came in, no matter which threads they come from. A failing task doesn't stop the ones after it.
 *
 * <p>Every task gets its own turn in the other executor, so many tasks can't block it. Every turn also runs all older tasks that are still waiting. That way, nothing gets stuck if the other
 * executor forgets a turn, like {@code Minecraft.getInstance()} does with all of its tasks when the player leaves a world.</p>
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
     * @param executor With {@code Runnable::run}, tasks run in the thread that adds them, except if another thread already runs tasks. That one also runs the new ones then.
     */
    public SerialExecutor(@NotNull Executor executor) {
        this.executor = Objects.requireNonNull(executor);
    }

    /**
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
