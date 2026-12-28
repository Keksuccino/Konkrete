package de.keksuccino.persephone.level;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Something that happens in the current level and that code can listen to, like the player entering a structure.
 *
 * <pre>{@code
 * LevelHook.Listener<PlayerDeath> listener = PlayerDeaths.DIED.register(death -> LOGGER.info(death.plainText()));
 * // Later, when it's not needed anymore
 * listener.remove();
 * }</pre>
 *
 * <p>All listeners run in the main thread of the client. They can get added and removed from every thread and at any time, even by a listener that runs right now, which affects the next run.
 * A listener that fails never stops the other ones. It stays registered, but only the first failure in a row gets logged.</p>
 */
public final class LevelHook<T> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String name;
    private final Runnable activator;
    private final List<Listener<T>> listeners = new CopyOnWriteArrayList<>();

    /**
     * @param name Only for the log.
     * @param activator Runs every time a listener gets registered, so the work behind the hook only has to start when someone needs it.
     */
    @ApiStatus.Internal
    public LevelHook(@NotNull String name, @NotNull Runnable activator) {
        this.name = name;
        this.activator = activator;
    }

    /**
     * Listeners run in the order they got registered in.
     */
    @NotNull
    public Listener<T> register(@NotNull Consumer<? super T> action) {
        Listener<T> listener = new Listener<>(this, action);
        this.listeners.add(listener);
        this.activator.run();
        return listener;
    }

    public boolean hasListeners() {
        return !this.listeners.isEmpty();
    }

    /**
     * Gets called by Persephone, never call this yourself.
     */
    @ApiStatus.Internal
    public void run(@NotNull T event) {
        for (Listener<T> listener : this.listeners) {
            listener.run(event);
        }
    }

    public static final class Listener<T> {

        private final LevelHook<T> hook;
        private final Consumer<? super T> action;
        private boolean failed;

        private Listener(@NotNull LevelHook<T> hook, @NotNull Consumer<? super T> action) {
            this.hook = hook;
            this.action = Objects.requireNonNull(action);
        }

        public void remove() {
            this.hook.listeners.remove(this);
        }

        private void run(@NotNull T event) {
            try {
                this.action.accept(event);
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] A listener of the level hook '{}' failed!", this.hook.name, ex);
                this.failed = true;
            }
        }

    }

}
