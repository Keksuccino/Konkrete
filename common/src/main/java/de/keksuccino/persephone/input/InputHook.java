package de.keksuccino.persephone.input;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * One kind of input, see {@link InputHooks}.
 *
 * <p>Listeners can get added and removed from every thread and at any time, even by a listener that runs right now, which affects the next input.
 * A listener that fails never stops the other ones. It stays registered, but only the first failure in a row gets logged.</p>
 */
public final class InputHook<E extends InputEvent> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String name;
    private final List<Listener> before = new CopyOnWriteArrayList<>();
    private final List<Listener> after = new CopyOnWriteArrayList<>();

    InputHook(@NotNull String name) {
        this.name = name;
    }

    /**
     * Registers a listener that runs before Minecraft and the open screen handle the input. It can take the input away from them with {@link InputEvent#consume()}.
     *
     * @return Needed to remove the listener again. It runs until {@link Listener#remove()} gets called, no matter which screen is open, so screens and widgets have to do that when they close.
     */
    @NotNull
    public Listener before(@NotNull Consumer<? super E> action) {
        return this.before(0, action);
    }

    /**
     * Registers a listener that runs before Minecraft and the open screen handle the input. It can take the input away from them with {@link InputEvent#consume()}.
     *
     * @param priority listeners with a higher priority run first, which matters because nobody else gets an input that got consumed. The default is 0, and listeners with the same priority run in the order they got registered in.
     *                 Screen overlays use {@link de.keksuccino.persephone.rendering.overlay.ScreenOverlays#INPUT_PRIORITY}, so the default only gets what they don't use.
     * @return Needed to remove the listener again. It runs until {@link Listener#remove()} gets called, no matter which screen is open, so screens and widgets have to do that when they close.
     */
    @NotNull
    public Listener before(int priority, @NotNull Consumer<? super E> action) {
        return this.register(this.before, priority, action);
    }

    /**
     * Registers a listener that runs after Minecraft and the open screen handled the input. It doesn't run for input that got consumed by a listener or that another mod canceled.
     * The input can already have changed a lot at this point, for example the screen that got it can be closed.
     *
     * @return Needed to remove the listener again. It runs until {@link Listener#remove()} gets called, no matter which screen is open, so screens and widgets have to do that when they close.
     */
    @NotNull
    public Listener after(@NotNull Consumer<? super E> action) {
        return this.register(this.after, 0, action);
    }

    // The hook only passes events of its own type to its listeners
    @SuppressWarnings("unchecked")
    @NotNull
    private Listener register(@NotNull List<Listener> listeners, int priority, @NotNull Consumer<? super E> action) {
        Listener listener = new Listener(this.name, listeners, priority, (Consumer<InputEvent>)Objects.requireNonNull(action));
        // Finding the right spot and adding it there has to happen in one step
        synchronized (listeners) {
            int index = listeners.size();
            while ((index > 0) && (listeners.get(index - 1).priority < priority)) index--;
            listeners.add(index, listener);
        }
        return listener;
    }

    boolean isUnused() {
        return this.before.isEmpty() && this.after.isEmpty();
    }

    /**
     * Runs the listeners that come before the game, until one of them consumes the event.
     */
    @NotNull
    E start(@NotNull E event) {
        event.hook = this;
        for (Listener listener : this.before) {
            listener.run(event);
            if (event.isConsumed()) break;
        }
        return event;
    }

    /**
     * Runs the listeners that come after the game.
     */
    void finish(@NotNull InputEvent event) {
        for (Listener listener : this.after) {
            listener.run(event);
        }
    }

    /**
     * A registered listener of an {@link InputHook}. Nothing removes it on its own, so keep this object to call {@link #remove()} when the listener isn't needed anymore. Until then, the hook also
     * keeps everything in memory that the listener uses, like a closed screen.
     */
    public static final class Listener {

        private final String hookName;
        private final List<Listener> owner;
        private final int priority;
        private final Consumer<InputEvent> action;
        private boolean failed;

        private Listener(@NotNull String hookName, @NotNull List<Listener> owner, int priority, @NotNull Consumer<InputEvent> action) {
            this.hookName = hookName;
            this.owner = owner;
            this.priority = priority;
            this.action = action;
        }

        /**
         * Stops the listener from getting any more input. Does nothing if it's already removed.
         */
        public void remove() {
            synchronized (this.owner) {
                this.owner.remove(this);
            }
        }

        private void run(@NotNull InputEvent event) {
            try {
                this.action.accept(event);
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] A listener of the input hook '{}' failed!", this.hookName, ex);
                this.failed = true;
            }
        }

    }

}
