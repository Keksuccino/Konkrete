package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Runs tasks in the main thread of the client, for example to continue there after something finished in the background:
 *
 * <pre>{@code
 * WebRequest.get(url).fetchAsync(WebResponse::readText).whenCompleteAsync((text, failure) -> {
 *     if (failure != null) {
 *         LOGGER.error("Failed to load the text", failure);
 *     } else {
 *         this.showText(text);
 *     }
 * }, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <ul>
 *     <li><b>Never wait for one of these tasks in the main thread</b>, for example with {@code join()}. It can only run when the main thread has time, so the game would freeze forever.</li>
 *     <li>Tasks always run in the order they came in, and never right away, even if they come from the main thread.</li>
 *     <li>If a task that got added with {@link #execute(Runnable)} fails, that gets logged. Futures keep all exceptions for themselves, so always handle the {@code failure} like in the example. That
 *     doesn't include exceptions of the code that runs in here, like {@code showText}. They don't get logged either, so catch them there.</li>
 *     <li>When the game closes, tasks that still wait get dropped, and new ones get ignored. Futures that need them never complete then. Everything that has to happen before the game closes belongs
 *     into {@link ClientHooks#onShutdown}.</li>
 *     <li>On dedicated servers, the tasks never run.</li>
 * </ul>
 *
 * <p>Better for this than {@code Minecraft.getInstance()}, which forgets all of its waiting tasks when the player leaves a world. Minecraft also runs all waiting tasks at once, so too many of them
 * freeze the game.</p>
 *
 * <p>For tasks that should run later or more than once, there is {@link TaskTimer}. See {@link BackgroundTask} for an overview of all classes for threads.</p>
 */
public final class ClientExecutor implements Executor {

    /** Runs tasks at the start of the next frame. Only uses a few milliseconds per frame, and keeps the rest for the next frames. The right one for almost everything. */
    public static final ClientExecutor INSTANCE = new ClientExecutor(TimeUnit.MILLISECONDS.toNanos(4L), true);
    /**
     * Runs tasks before the next tick, right before {@link ClientHooks#TICK_START}. Always runs all tasks that are waiting, no matter how long it takes.
     * Tasks that get added by a running one wait for the next tick, so tasks can count ticks by adding themselves again.
     */
    public static final ClientExecutor TICK_START = new ClientExecutor(Long.MAX_VALUE, false);
    /** Like {@link #TICK_START}, but after the tick, right after {@link ClientHooks#TICK_END}. */
    public static final ClientExecutor TICK_END = new ClientExecutor(Long.MAX_VALUE, false);

    private static final Logger LOGGER = LogManager.getLogger();

    static {
        ClientHooks.onShutdown(() -> {
            INSTANCE.shutdown();
            TICK_START.shutdown();
            TICK_END.shutdown();
        });
    }

    private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final long maxNanosPerRun;
    private final boolean runsNewTasksRightAway;
    private volatile boolean shutDown = false;

    /**
     * @param runsNewTasksRightAway If tasks that get added while other tasks run can still run in the same turn. Needs a time limit, otherwise a task that adds itself again would freeze the game.
     */
    ClientExecutor(long maxNanosPerRun, boolean runsNewTasksRightAway) {
        this.maxNanosPerRun = maxNanosPerRun;
        this.runsNewTasksRightAway = runsNewTasksRightAway;
    }

    @Override
    public void execute(@NotNull Runnable task) {
        Objects.requireNonNull(task);
        if (!this.shutDown) this.tasks.add(task);
    }

    /**
     * Gets called by the game, never call this yourself. Runs at least one task, so slow ones can't stop all other ones.
     */
    @ApiStatus.Internal
    public void runTasks() {
        if (this.tasks.isEmpty()) return;
        int maxTasks = this.runsNewTasksRightAway ? Integer.MAX_VALUE : this.tasks.size();
        long startNanos = System.nanoTime();
        for (int i = 0; i < maxTasks; i++) {
            Runnable task = this.tasks.poll();
            if (task == null) return;
            try {
                task.run();
            } catch (Exception ex) {
                LOGGER.error("[PERSEPHONE] A task in the main thread failed!", ex);
            }
            if ((System.nanoTime() - startNanos) >= this.maxNanosPerRun) return;
        }
    }

    void shutdown() {
        this.shutDown = true;
        this.tasks.clear();
    }

}
