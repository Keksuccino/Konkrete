package de.keksuccino.persephone.lifecycle;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A moment in the life of the client that code can hook into, see {@link ClientHooks}.
 *
 * <p>Listeners can get added and removed from every thread and at any time, even by a listener that runs right now, which affects the next run.
 * A listener that fails never stops the other ones. It stays registered, but only the first failure in a row gets logged, so listeners that run every frame can't flood the log.</p>
 */
public final class ClientHook {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String name;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    ClientHook(@NotNull String name) {
        this.name = name;
    }

    /**
     * Listeners run in the order they got registered in.
     */
    @NotNull
    public Listener register(@NotNull Runnable action) {
        Listener listener = new Listener(this, action);
        this.listeners.add(listener);
        return listener;
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public void run() {
        for (Listener listener : this.listeners) {
            listener.run();
        }
    }

    /**
     * Runs every listener one last time, the newest one first, because it can depend on things that got set up before it.
     */
    void runLastTime() {
        while (!this.listeners.isEmpty()) {
            for (Listener listener : List.copyOf(this.listeners).reversed()) {
                this.runLastTime(listener);
            }
        }
    }

    /**
     * Does nothing if the listener already ran one last time or got removed.
     */
    void runLastTime(@NotNull Listener listener) {
        if (this.listeners.remove(listener)) listener.run();
    }

    public static final class Listener {

        private final ClientHook hook;
        private final Runnable action;
        private boolean failed;

        private Listener(@NotNull ClientHook hook, @NotNull Runnable action) {
            this.hook = hook;
            this.action = Objects.requireNonNull(action);
        }

        public void remove() {
            this.hook.listeners.remove(this);
        }

        private void run() {
            try {
                this.action.run();
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] A listener of the client hook '{}' failed!", this.hook.name, ex);
                this.failed = true;
            }
        }

    }

}
