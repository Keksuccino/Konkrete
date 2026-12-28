package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * A delayed or repeated task of a {@link TaskTimer}. All methods can get called from every thread.
 */
public final class ScheduledTask {

    private static final Logger LOGGER = LogManager.getLogger();

    private final Executor executor;
    private final TaskTimer.Clock clock;
    private final Repeat repeat;
    private final long repeatNanos;
    private final Consumer<ScheduledTask> action;
    private volatile State state = State.ACTIVE;
    /** Only gets used while holding the lock of the task. */
    @Nullable
    private Future<?> waiting;
    // The task is always only at one place, either waiting for its time, waiting in the executor, or running. So these two are never used by two threads at once.
    private long plannedStartNanos;
    private boolean failed = false;

    ScheduledTask(@NotNull Executor executor, @NotNull TaskTimer.Clock clock, @NotNull Repeat repeat, long repeatNanos, @NotNull Consumer<ScheduledTask> action) {
        this.executor = executor;
        this.clock = clock;
        this.repeat = repeat;
        this.repeatNanos = repeatNanos;
        this.action = Objects.requireNonNull(action);
    }

    /**
     * The task never starts again after this, not even if it already waits for the main thread. If it runs right now, it still finishes this run. Does nothing if the task is already done.
     */
    public void cancel() {
        synchronized (this) {
            if (this.state != State.ACTIVE) return;
            this.state = State.CANCELLED;
            if (this.waiting != null) this.waiting.cancel(false);
        }
    }

    public boolean isCancelled() {
        return this.state == State.CANCELLED;
    }

    /**
     * @return If the task never starts again, because it got cancelled or was a delayed task that already ran.
     */
    public boolean isDone() {
        return this.state != State.ACTIVE;
    }

    void start(long delayNanos) {
        this.plannedStartNanos = this.clock.nanoTime() + delayNanos;
        this.waitFor(delayNanos);
    }

    private void waitFor(long delayNanos) {
        // Uses the lock, so cancelling the task at the same time can't miss that it waits again
        synchronized (this) {
            if (this.state != State.ACTIVE) return;
            try {
                this.waiting = this.clock.schedule(this::handOver, delayNanos);
            } catch (RejectedExecutionException ex) {
                // The game closes
                this.state = State.CANCELLED;
            }
        }
    }

    /**
     * Runs in the thread that all timers share, so it must never do any real work.
     */
    private void handOver() {
        if (this.state != State.ACTIVE) return;
        if (ClientHooks.isShuttingDown()) {
            this.cancel();
            return;
        }
        try {
            this.executor.execute(this::run);
        } catch (RejectedExecutionException ex) {
            this.cancel();
        }
    }

    private void run() {
        if (this.state != State.ACTIVE) return;
        try {
            this.action.accept(this);
            this.failed = false;
        } catch (Throwable ex) {
            if (!this.failed) LOGGER.error("[PERSEPHONE] A delayed or repeated task failed!", ex);
            this.failed = true;
        }
        if (this.repeat == Repeat.NEVER) {
            this.finish();
        } else {
            this.waitFor(this.getNextDelay());
        }
    }

    private synchronized void finish() {
        if (this.state == State.ACTIVE) this.state = State.FINISHED;
    }

    private long getNextDelay() {
        if (this.repeat == Repeat.WITH_PAUSE) return this.repeatNanos;
        long now = this.clock.nanoTime();
        // Calculates with the planned start instead of the real one, so small delays don't add up. If the next start is already over, all missed ones get skipped.
        long delay = Math.max(0L, this.repeatNanos - (now - this.plannedStartNanos));
        this.plannedStartNanos = now + delay;
        return delay;
    }

    enum Repeat {

        NEVER,
        /** From start to start. */
        WITH_INTERVAL,
        /** From end to start. */
        WITH_PAUSE

    }

    private enum State {

        ACTIVE,
        FINISHED,
        CANCELLED

    }

}
