package de.keksuccino.persephone.threading;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * Work that runs once in the background and can return a result. For everything that mostly waits, like web requests and reading files, so the main thread doesn't have to wait for it.
 *
 * <p>There are different classes for different kinds of work:</p>
 * <ul>
 *     <li><b>Waiting for files or the web, once:</b> this class.</li>
 *     <li><b>Heavy or endless work</b>, like decoding images: {@link DaemonThreads}.</li>
 *     <li><b>Something in the main thread of the client</b>, for example to use a result there: {@link ClientExecutor}.</li>
 *     <li><b>Later, or again and again</b>, in the main thread or in the background: {@link TaskTimer}.</li>
 *     <li><b>Values that take long to load, but are needed in every frame:</b> {@link RefreshingCache}.</li>
 *     <li><b>Tasks that must run one after another:</b> {@link SerialExecutor}.</li>
 * </ul>
 *
 * <pre>{@code
 * BackgroundTask.start("MyMod-NewsLoader", () -> loadNews()).whenCompleteAsync((news, failure) -> {
 *     if (failure != null) {
 *         LOGGER.error("Failed to load the news", failure);
 *     } else {
 *         this.showNews(news);
 *     }
 * }, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <ul>
 *     <li><b>Nothing logs exceptions.</b> They only end up in the future, so always handle them like in the example.</li>
 *     <li>Tasks are virtual threads, which share a few real ones between all mods. Work that calculates for a long time or waits in native code blocks the tasks of everybody, so it belongs into
 *     {@code DaemonThreads}.</li>
 *     <li>Unlike for normal futures, {@link #cancel(boolean)} and {@link #orTimeout} also interrupt the thread of the work. That stops most things that wait, like web requests and
 *     {@link Thread#sleep(long)}, but not {@link #join()} and reading files. Code that only calculates goes on until it checks {@link Thread#interrupted()}. Cancelling a future that got created from
 *     the task, like the one that {@link #thenApply} returns, doesn't stop anything.</li>
 *     <li>When the game closes, nothing waits for running tasks, they just end somewhere in the middle. What has to get finished belongs into
 *     {@link de.keksuccino.persephone.lifecycle.ClientHooks#onShutdown(Runnable)}.</li>
 * </ul>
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
     * Starts the work in a new virtual thread right away. If it throws an exception, the task fails with it, but <b>nothing logs that</b>. So handle it with {@link #whenComplete} or in the work
     * itself.
     *
     * @param threadName The name of the thread in logs. Should start with the name of the mod and say what the thread does, like {@code MyMod-NewsLoader}.
     * @param work Should only do things that wait, like loading a file. Heavy work belongs into {@link DaemonThreads}.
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
