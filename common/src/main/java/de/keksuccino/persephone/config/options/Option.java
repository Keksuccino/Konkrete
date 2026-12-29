package de.keksuccino.persephone.config.options;

import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.JsonConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * An option of a mod, declared in a {@link ModOptions} class. It always has a value, can have limits and tells listeners about changes.
 *
 * <p>Changed values apply and get saved right away. Values that are not allowed become the closest allowed one, or get ignored if there is none. Never modify the object that {@link #getValue()}
 * returns, for example a list, because that saves nothing and calls no listeners. Set a changed copy of it instead.</p>
 */
public final class Option<T> extends ConfigValue<T> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final ModOptions options;
    @Nullable
    private final OptionLimits<T> limits;
    private final List<JsonConfig.ValuePath> previousPaths;
    private final List<RegisteredListener<T>> listeners = new CopyOnWriteArrayList<>();

    Option(@NotNull ModOptions options, @NotNull OptionBuilder<T> builder) {
        super(options, builder.path, builder.type, builder.defaultValue, true);
        this.options = options;
        this.limits = builder.limits;
        this.previousPaths = List.copyOf(builder.previousPaths);
        if (!this.isAllowed(builder.defaultValue)) throw new IllegalArgumentException("The default value of option '" + builder.path + "' isn't allowed by its limits: " + builder.defaultValue);
    }

    /**
     * Calls the listener with the new value after every change, also for changes that come from {@link ModOptions#reload()}.
     *
     * <p><b>It doesn't get called for the current value.</b> If something depends on the option from the start, also apply {@link #getValue()} once. Setting the value that the option already has
     * doesn't call it either.</p>
     *
     * <p>It runs in the thread that changed the option, or in one that changes another option of the mod at the same time. If it needs a certain thread, use {@link #onChange(Executor, Consumer)}.
     * Things that don't exist for the whole game, like screens, have to remove their listeners when they are done.</p>
     */
    @NotNull
    public Listener onChange(@NotNull Consumer<? super T> action) {
        return this.onChange(Runnable::run, action);
    }

    /**
     * Calls the listener with the new value after every change, but in the given executor. <b>It doesn't get called for the current value</b>, so also apply {@link #getValue()} once if something
     * depends on the option from the start. Everything else is the same as for {@link #onChange(Consumer)}.
     *
     * @param executor For example {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} for the main thread of the client.
     */
    @NotNull
    public Listener onChange(@NotNull Executor executor, @NotNull Consumer<? super T> action) {
        RegisteredListener<T> listener = new RegisteredListener<>(this, Objects.requireNonNull(executor), Objects.requireNonNull(action));
        this.listeners.add(listener);
        return listener;
    }

    /**
     * If the option would store exactly this value.
     */
    public boolean isAllowed(@NotNull T value) {
        return this.limits == null || value.equals(this.limits.limit(value));
    }

    @Nullable
    public OptionLimits<T> getLimits() {
        return this.limits;
    }

    /**
     * Changes the option, saves it right away in the thread that calls this, and then calls the listeners.
     *
     * <p>If the limits of the option don't allow the value, it becomes the closest allowed one, or gets ignored if there is none. So {@link #getValue()} can return something else after this. If the
     * file can't get written, the option still keeps the new value until the game closes.</p>
     *
     * @param value {@code null} resets the option to its default.
     * @throws IllegalArgumentException If the value can't get stored as JSON. That happens with {@code NaN} and infinite numbers, so decimal numbers that get calculated should have a
     *         {@link NumberRange}.
     */
    @NotNull
    @Override
    public Option<T> setValue(@Nullable T value) {
        this.options.runChange(() -> super.setValue(value));
        return this;
    }

    @NotNull
    @Override
    public Option<T> update(@NotNull UnaryOperator<T> updater) {
        this.options.runChange(() -> super.update(updater));
        return this;
    }

    @NotNull
    @Override
    public Option<T> resetToDefault() {
        super.resetToDefault();
        return this;
    }

    @NotNull
    @Override
    public Option<T> remove() {
        this.options.runChange(super::remove);
        return this;
    }

    @Nullable
    @Override
    protected T limitValue(@NotNull T value) {
        return this.limits != null ? this.limits.limit(value) : value;
    }

    @NotNull
    @Override
    protected List<JsonConfig.ValuePath> getPreviousPaths() {
        return this.previousPaths;
    }

    @Override
    protected void onValueChanged(@Nullable T previousValue, @Nullable T newValue) {
        if (this.listeners.isEmpty() || newValue == null) return;
        this.options.addNotification(() -> {
            for (RegisteredListener<T> listener : this.listeners) {
                listener.notifyChange(newValue);
            }
        });
    }

    /**
     * A listener that got added to an option.
     */
    public interface Listener {

        /**
         * After this, the listener never gets called again, not even for changes that are still waiting in its executor.
         */
        void remove();

    }

    private static final class RegisteredListener<T> implements Listener {

        private final Option<T> option;
        private final Executor executor;
        private final Consumer<? super T> action;
        private volatile boolean removed;

        private RegisteredListener(@NotNull Option<T> option, @NotNull Executor executor, @NotNull Consumer<? super T> action) {
            this.option = option;
            this.executor = executor;
            this.action = action;
        }

        @Override
        public void remove() {
            this.removed = true;
            this.option.listeners.remove(this);
        }

        // Must never throw anything, because that would stop the listeners of all other changes too
        private void notifyChange(@NotNull T newValue) {
            try {
                this.executor.execute(() -> this.run(newValue));
            } catch (Throwable ex) {
                this.logFailure(ex);
            }
        }

        private void run(@NotNull T newValue) {
            if (this.removed) return;
            try {
                this.action.accept(newValue);
            } catch (Throwable ex) {
                this.logFailure(ex);
            }
        }

        private void logFailure(@NotNull Throwable ex) {
            LOGGER.error("[PERSEPHONE] A listener of the option '{}' failed!", this.option.getQualifiedKey(), ex);
        }

    }

}
