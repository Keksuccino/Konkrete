package de.keksuccino.persephone.registry;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The listeners for everything of one kind that got skipped because of the thread or the side, see {@link Configurable#onSkipped()}. Mods add theirs through the registry or parser of that kind.
 */
@ApiStatus.Internal
public final class SkipListeners<T> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final List<Consumer<T>> listeners = new CopyOnWriteArrayList<>();

    public void add(@NotNull Consumer<T> listener) {
        this.listeners.add(Objects.requireNonNull(listener));
    }

    public void remove(@NotNull Consumer<T> listener) {
        this.listeners.remove(listener);
    }

    /**
     * Never throws an exception, because a broken listener must not stop the code that only wanted to skip something.
     */
    public void notifyAbout(@NotNull T skipped) {
        for (Consumer<T> listener : this.listeners) {
            try {
                listener.accept(skipped);
            } catch (RuntimeException ex) {
                LOGGER.error("[PERSEPHONE] A listener for skipped things failed: {}", skipped, ex);
            }
        }
    }

}
