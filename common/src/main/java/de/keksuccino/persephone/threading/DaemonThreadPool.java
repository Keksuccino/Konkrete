package de.keksuccino.persephone.threading;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/**
 * The pool of {@link DaemonThreads#newPool}.
 */
final class DaemonThreadPool extends ScheduledThreadPoolExecutor {

    private static final Logger LOGGER = LogManager.getLogger();

    /** NULL if the client already closes. The pool then is shut down before its constructor is done. */
    @Nullable
    private final ClientHook.Listener shutdownListener;

    DaemonThreadPool(@NotNull String name, int threads) {
        super(threads, DaemonThreads.factory(name));
        this.setRemoveOnCancelPolicy(true);
        this.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.shutdownListener = ClientHooks.onShutdown(this::shutdownNow);
    }

    /**
     * This kind of pool wraps every task into a future, which hides exceptions. Repeated tasks would just stop without any hint.
     */
    @Override
    protected void afterExecute(Runnable task, Throwable failure) {
        super.afterExecute(task, failure);
        if ((task instanceof Future<?> future) && (future.state() == Future.State.FAILED)) LOGGER.error("[PERSEPHONE] A task in the thread '{}' failed!", Thread.currentThread().getName(), future.exceptionNow());
    }

    /**
     * Pools that got shut down by their owner must not stay in memory until the game closes.
     */
    @Override
    protected void terminated() {
        super.terminated();
        if (this.shutdownListener != null) this.shutdownListener.remove();
    }

}
