package de.keksuccino.persephone.threading;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * Work that runs in its own virtual thread, so it never blocks the main thread and never keeps the game open.<br>
 * Unlike with normal futures, {@link #cancel(boolean)} really stops the work by interrupting its thread, and so does {@link #orTimeout}.
 * That only works on the task itself, not on futures that got created from it, like the one {@link #thenApply} returns.
 *
 * <p>Use {@code task.thenAcceptAsync(result -> ..., ClientExecutor.INSTANCE)} to continue in the main thread.</p>
 */
public final class BackgroundTask<T> extends CompletableFuture<T> {

    private final Thread thread;

    private BackgroundTask(@NotNull String threadName, @NotNull Callable<? extends T> work) {
        this.thread = Thread.ofVirtual().name(threadName).unstarted(() -> this.run(work));
        // If something else than the work itself completes the task, nobody needs the result of the work anymore
        this.whenComplete((result, failure) -> {
            if (Thread.currentThread() != this.thread) this.thread.interrupt();
        });
    }

    /**
     * Starts the work right away. If it throws an exception, the task fails with it.
     */
    @NotNull
    public static <T> BackgroundTask<T> start(@NotNull String threadName, @NotNull Callable<? extends T> work) {
        BackgroundTask<T> task = new BackgroundTask<>(threadName, work);
        task.thread.start();
        return task;
    }

    private void run(@NotNull Callable<? extends T> work) {
        try {
            this.complete(work.call());
        } catch (Throwable ex) {
            this.completeExceptionally(ex);
        }
    }

    /**
     * Futures that get created from the task are normal futures, because they have no work of their own that could get stopped.
     */
    @Override
    public <U> CompletableFuture<U> newIncompleteFuture() {
        return new CompletableFuture<>();
    }

}
