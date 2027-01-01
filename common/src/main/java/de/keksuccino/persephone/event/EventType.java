package de.keksuccino.persephone.event;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.ConfigurableSettings;
import de.keksuccino.persephone.registry.Describable;
import de.keksuccino.persephone.registry.DescribableBuilder;
import de.keksuccino.persephone.text.Translations;
import de.keksuccino.persephone.util.LogCooldownTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Something that happens, for example that the player breaks a block. Code can listen to it with typed data, and users can pick it from a list for their setups, where its data becomes {@code $$} variables.
 *
 * <pre>{@code
 * // Persephone's own events are in the classes of the package event.client
 * EventType.Listener listener = BlockEvents.BROKEN.listen(event -> LOGGER.info("Broke {}", event.state()));
 * // Later, when it's not needed anymore
 * listener.remove();
 * }</pre>
 *
 * <p>For events that users picked, there is {@link EventTrigger}.</p>
 *
 * <p>To add an event, create a class for its data, mostly a record. Then the event is only a constant that gets registered once while the game starts:</p>
 * <pre>{@code
 * public static final EventType<CoinsChange> COINS_CHANGED = EventType.<CoinsChange>builder("mymod_coins_changed", Availability.WORLD)
 *         .variable("old_coins", ParameterType.INTEGER, change -> ParameterSyntax.write(change.oldCoins()))
 *         .variable("new_coins", ParameterType.INTEGER, change -> ParameterSyntax.write(change.newCoins()))
 *         .localizationKey("mymod.events.coins_changed")
 *         .category(Category.PLAYER)
 *         .build();
 *
 * // While the game starts
 * EventRegistry.register("mymod", COINS_CHANGED);
 * // Every time it happens
 * COINS_CHANGED.fire(new CoinsChange(oldCoins, newCoins));
 * }</pre>
 *
 * <p>Listeners can get added and removed from every thread and at any time, even by a listener that runs right now. New ones start with the next event, and removed ones don't run anymore. They run in the order they got added in, in the
 * thread that the event happens in, which is the main thread for all events of Persephone. A listener that fails never stops the other ones. It stays there, but only the first failure in a row gets logged.</p>
 *
 * @param <T> The data of a single time that this happens.
 */
public final class EventType<T> implements Describable {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(10_000L, 256, 100_000L);
    private static final int MAX_DEPTH = 32;
    private static final ThreadLocal<Chain> CHAIN = ThreadLocal.withInitial(Chain::new);

    private final ConfigurableSettings settings;
    private final List<Variable<T>> variables;
    private final List<Parameter> variableDefinitions;
    private final Function<? super T, ConditionContext> conditionContext;
    @Nullable
    private final Source<T> source;
    /** Adding and removing needs a lock on this list, because the source has to start and stop together with it. */
    private final List<RegisteredListener<T>> listeners = new CopyOnWriteArrayList<>();
    /** Only exists while the source runs. */
    @Nullable
    private Runnable stopSource;

    private EventType(@NotNull ConfigurableSettings settings, @NotNull List<Variable<T>> variables, @NotNull Function<? super T, ConditionContext> conditionContext, @Nullable Source<T> source) {
        this.settings = settings;
        this.variables = variables;
        this.variableDefinitions = variables.stream().map(Variable::definition).toList();
        this.conditionContext = conditionContext;
        this.source = source;
    }

    /**
     * Starts a new event. {@link EventRegistry#register} makes the finished one usable in the setups of users. Events that only code uses also work without that.
     *
     * @param id Has to be unique across all mods, so start it with your mod ID, like {@code mymod_coins_changed}. Can only have the characters {@code a-z}, {@code 0-9}, {@code _} and {@code -}. Files of users have it, so if it changes
     *           one day, add the old one with {@link Builder#legacyIdentifiers(String...)}.
     * @param availability Where this can happen. If it's more than one place, use {@link #builder(String, List)}.
     * @param <T> The data of the event. Java can't find it out on its own, so always write it in front of the method, like {@code EventType.<CoinsChange>builder(...)}.
     */
    @NotNull
    public static <T> Builder<T> builder(@NotNull String id, @NotNull Availability availability) {
        return builder(id, List.of(availability));
    }

    /**
     * Starts a new event that can happen in more than one place, see {@link #builder(String, Availability)}.
     *
     * @param availability At least one place, see {@link #getAvailability()}.
     */
    @NotNull
    public static <T> Builder<T> builder(@NotNull String id, @NotNull List<Availability> availability) {
        return new Builder<>(id, availability);
    }

    // ---------------------------------------- Listening ----------------------------------------

    /**
     * Runs the action every time this happens.
     *
     * @return Needed to remove the listener again. It runs until {@link Listener#remove()} gets called, no matter which screen or world is open. Always do that when nobody needs it anymore, because a lot of events only cost performance
     *         while someone listens to them.
     */
    @NotNull
    public Listener listen(@NotNull Consumer<? super T> action) {
        Objects.requireNonNull(action);
        return this.listenToContext(context -> action.accept(context.getData()));
    }

    /**
     * Runs the action only the next time this happens. The listener is already gone then, so the action can make the event happen again.
     *
     * @return Only needed to remove the listener before it happened.
     */
    @NotNull
    public Listener listenOnce(@NotNull Consumer<? super T> action) {
        Objects.requireNonNull(action);
        AtomicBoolean happened = new AtomicBoolean();
        AtomicReference<Listener> reference = new AtomicReference<>();
        Listener listener = this.listen(data -> {
            if (!happened.compareAndSet(false, true)) return;
            Listener self = reference.get();
            if (self != null) self.remove();
            action.accept(data);
        });
        reference.set(listener);
        // It can happen in another thread before the reference is there
        if (happened.get()) listener.remove();
        return listener;
    }

    /**
     * Like {@link #listen}, but for code that also needs the variables.
     */
    @NotNull
    Listener listenToContext(@NotNull Consumer<? super EventContext<T>> action) {
        RegisteredListener<T> listener = new RegisteredListener<>(this, action);
        synchronized (this.listeners) {
            this.listeners.add(listener);
            if (this.listeners.size() == 1) this.startSource();
        }
        return listener;
    }

    private void removeListener(@NotNull RegisteredListener<T> listener) {
        synchronized (this.listeners) {
            if (this.listeners.remove(listener) && this.listeners.isEmpty()) this.stopSource();
        }
    }

    /**
     * Tells if someone listens. Fast enough for everything, so code can ask this before it does expensive work to find out if something happened.
     */
    public boolean hasListeners() {
        return !this.listeners.isEmpty();
    }

    // A source that fails must not stop the code that only wanted to add or remove a listener

    private void startSource() {
        if (this.source == null) return;
        try {
            this.stopSource = Objects.requireNonNull(this.source.start(this), "The source returned nothing that stops it");
        } catch (Exception | LinkageError ex) {
            LOGGER.error("[PERSEPHONE] Failed to start the source of the event '{}', so it never happens!", this.getIdentifier(), ex);
        }
    }

    private void stopSource() {
        Runnable stop = this.stopSource;
        this.stopSource = null;
        if (stop == null) return;
        try {
            stop.run();
        } catch (Exception | LinkageError ex) {
            LOGGER.error("[PERSEPHONE] Failed to stop the source of the event '{}'!", this.getIdentifier(), ex);
        }
    }

    // ---------------------------------------- Firing ----------------------------------------

    /**
     * Tells all listeners that this happened right now, and returns when all of them are done. Only the mod that the event belongs to should call this, always in the same thread, and best in the main thread.
     *
     * <p>If listeners make events happen that again make events happen, and so on, this stops at some point, so setups of a user that trigger each other can't crash or freeze the game. From then on, all events in this thread get
     * ignored until the listeners of the first one are done.</p>
     *
     * @param data Must never change, because setups of users can read it later too, for example after a delay. So it needs a copy of everything that can be different then, like the position of an entity.
     *             The entity itself can be in there too, for code that listens, but no variable should read something from it that can change.
     */
    public void fire(@NotNull T data) {
        Objects.requireNonNull(data);
        if (this.listeners.isEmpty()) return;
        Chain chain = CHAIN.get();
        if (chain.depth >= MAX_DEPTH) {
            chain.broken = true;
            if (LOG_COOLDOWN.tryAcquire(this.getIdentifier(), System.currentTimeMillis())) LOGGER.error("[PERSEPHONE] The event '{}' got ignored, because its listeners trigger each other again and again!", this.getIdentifier());
        }
        if (chain.broken) return;
        EventContext<T> context = new EventContext<>(this, data);
        chain.depth++;
        try {
            for (RegisteredListener<T> listener : this.listeners) {
                listener.run(context);
            }
        } finally {
            chain.depth--;
            if (chain.depth == 0) chain.broken = false;
        }
    }

    /**
     * Like {@link #fire(Object)}, but only creates the data if someone listens. For events that happen a lot, or whose data is expensive.
     *
     * @param data If it throws an exception, that gets logged, and nobody gets told about the event.
     */
    public void fireLazily(@NotNull Supplier<? extends T> data) {
        if (this.listeners.isEmpty()) return;
        T created;
        try {
            created = Objects.requireNonNull(data.get());
        } catch (Exception | LinkageError ex) {
            if (LOG_COOLDOWN.tryAcquire("data:" + this.getIdentifier(), System.currentTimeMillis())) LOGGER.error("[PERSEPHONE] Failed to create the data of the event '{}'!", this.getIdentifier(), ex);
            return;
        }
        this.fire(created);
    }

    // ---------------------------------------- Variables ----------------------------------------

    /**
     * Describes the variables that setups of users can use as {@code $$name} when this happens, so user interfaces can list and explain them. They have a type, a description and mostly an example, but no display name, because people
     * type exactly the name.
     *
     * @return Always the same ones, in the order they should get shown in.
     */
    @NotNull
    public List<Parameter> getVariables() {
        return this.variableDefinitions;
    }

    @NotNull
    LocalVariables createVariables(@NotNull T data) {
        if (this.variables.isEmpty()) return LocalVariables.EMPTY;
        LocalVariables.Builder builder = LocalVariables.builder();
        for (Variable<T> variable : this.variables) builder.variable(variable.definition(), new VariableValue<>(variable.getter(), data));
        return builder.build();
    }

    @NotNull
    ConditionContext createConditionContext(@NotNull T data) {
        return this.conditionContext.apply(data);
    }

    // ---------------------------------------- Description ----------------------------------------

    @Override
    @NotNull
    public String getIdentifier() {
        return this.settings.id();
    }

    @Override
    @NotNull
    public List<String> getLegacyIdentifiers() {
        return this.settings.legacyIdentifiers();
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return this.settings.displayName().get();
    }

    @Override
    @Nullable
    public String getDescription() {
        return this.settings.description().get();
    }

    /**
     * Tells in a few words when this happens, like {@code When the player breaks a block}, so user interfaces can show why something runs. It follows the language of the game, so don't keep it.
     *
     * @return The {@linkplain #getDisplayName() name} if there is no such text.
     */
    @NotNull
    public String getSentence() {
        String key = this.settings.localizationKey();
        String sentence = (key != null) ? Translations.find(key + ".sentence") : null;
        return (sentence != null) ? sentence : this.getDisplayName();
    }

    @Override
    @NotNull
    public Category getCategory() {
        return this.settings.category();
    }

    @Override
    @Nullable
    public String getSuccessor() {
        return this.settings.successor();
    }

    /**
     * Where this can happen. This only informs the user.
     *
     * @return At least one place, and always the same ones.
     */
    @NotNull
    public List<Availability> getAvailability() {
        return this.settings.availability();
    }

    @Override
    @NotNull
    public String toString() {
        return "event " + this.getIdentifier();
    }

    // ---------------------------------------- Other Classes ----------------------------------------

    /**
     * The connection between an event and the code that listens to it. Nothing ends it on its own, so keep this object to call {@link #remove()}. Until then, everything that the listener uses stays in memory, like a closed screen.
     */
    public interface Listener {

        /**
         * Stops the listener, which doesn't run anymore after this. Only if it runs in another thread right now, it still finishes that. Does nothing if it's already removed.
         */
        void remove();

    }

    /**
     * Finds out when something happens, for events that need work for that, like comparing a value after every tick. It only runs while there are listeners, so events that nobody uses cost nothing.
     *
     * <pre>{@code
     * // For something that Persephone or another mod already has a hook for
     * .source(event -> PlayerDeaths.DIED.register(event::fire)::remove)
     * // For a value that has to get compared after every tick
     * .source(event -> {
     *     int[] lastCoins = {-1};
     *     return ClientHooks.TICK_END.register(() -> {
     *         int oldCoins = lastCoins[0];
     *         lastCoins[0] = MyMod.getCoins();
     *         // The first tick only finds out how many coins there already are
     *         if ((oldCoins >= 0) && (oldCoins != lastCoins[0])) event.fire(new CoinsChange(oldCoins, lastCoins[0]));
     *     })::remove;
     * })
     * }</pre>
     */
    @FunctionalInterface
    public interface Source<T> {

        /**
         * Gets called every time the first listener gets added. That can happen in every thread and also while the game still starts, so this should only register something, and do everything else later in the main thread.
         *
         * <p>What is already the case at that moment should not count as event. For example, if the player is already in a biome, they only enter the next one.</p>
         *
         * @param event Call {@link EventType#fire} on it.
         * @return Stops everything again. Gets called when the last listener is gone, also in every thread. After that, the source can get started again.
         */
        @NotNull
        Runnable start(@NotNull EventType<T> event);

    }

    /**
     * The events that run inside of each other in a thread right now, because their listeners made other events happen.
     */
    private static final class Chain {

        private int depth = 0;
        /**
         * If the chain got too long, so everything in it gets ignored until it's over. A limit for the depth alone isn't enough: if two listeners of an event make the same event happen again, the number of runs doubles with every level,
         * and the game would freeze long before all of them reached the limit.
         */
        private boolean broken = false;

    }

    private static final class RegisteredListener<T> implements Listener {

        private final EventType<T> event;
        private final Consumer<? super EventContext<T>> action;
        private volatile boolean removed = false;
        private volatile boolean failed = false;

        private RegisteredListener(@NotNull EventType<T> event, @NotNull Consumer<? super EventContext<T>> action) {
            this.event = event;
            this.action = Objects.requireNonNull(action);
        }

        @Override
        public void remove() {
            this.removed = true;
            this.event.removeListener(this);
        }

        private void run(@NotNull EventContext<T> context) {
            // The list of an event that runs right now still has it
            if (this.removed) return;
            try {
                this.action.accept(context);
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                if (!this.failed) LOGGER.error("[PERSEPHONE] A listener of the event '{}' failed!", this.event.getIdentifier(), ex);
                this.failed = true;
            }
        }

    }

    private record Variable<T>(@NotNull Parameter definition, @NotNull Function<? super T, String> getter) {
    }

    /**
     * The value of a variable for a single event. Gets created when something asks for it the first time, and stays the same after that. If two threads do that at once, both get the same value.
     */
    private static final class VariableValue<T> implements Supplier<String> {

        private final Function<? super T, String> getter;
        private final T data;
        @Nullable
        private volatile String value;

        private VariableValue(@NotNull Function<? super T, String> getter, @NotNull T data) {
            this.getter = getter;
            this.data = data;
        }

        @Override
        @NotNull
        public String get() {
            String current = this.value;
            if (current == null) {
                current = Objects.requireNonNullElse(this.getter.apply(this.data), "");
                this.value = current;
            }
            return current;
        }

    }

    /**
     * {@link #localizationKey(String)} sets where all texts come from. With the key {@code mymod.events.coins_changed} and a variable {@code new_coins}, these are:
     *
     * <ul>
     *     <li>{@code mymod.events.coins_changed.name} and {@code mymod.events.coins_changed.desc}</li>
     *     <li>{@code mymod.events.coins_changed.sentence}, see {@link EventType#getSentence()}</li>
     *     <li>{@code mymod.events.coins_changed.variables.new_coins.desc}. Variables that already have a key keep it.</li>
     * </ul>
     */
    public static final class Builder<T> extends DescribableBuilder<Builder<T>> {

        private final List<Variable<T>> variables = new ArrayList<>();
        private Function<? super T, ConditionContext> conditionContext = data -> ConditionContext.DEFAULT;
        @Nullable
        private Source<T> source;

        private Builder(@NotNull String id, @NotNull List<Availability> availability) {
            super(id, availability);
            if (availability.isEmpty()) throw new IllegalArgumentException("[PERSEPHONE] The event '" + id + "' has to be able to happen somewhere!");
        }

        @Override
        @NotNull
        protected Builder<T> self() {
            return this;
        }

        /**
         * Adds a variable that setups of users can use as {@code $$name}.
         *
         * @param name People write it in their texts, so if it has to change one day, the old one has to become a {@linkplain Parameter.Builder#legacyNames legacy name} of the definition. Can have letters, digits, {@code _}, {@code -} and {@code .} in it.
         * @param value Gets the text from the data of the event. Only gets called if something uses the variable, which can be a long time later and in any thread. An empty text or NULL means that there is no value.
         *              {@link de.keksuccino.persephone.parameter.ParameterSyntax} writes numbers and enums in the right way.
         * @throws IllegalArgumentException If the name isn't {@linkplain LocalVariables#isValidName(String) valid}, or if there already is a variable with the same name.
         */
        @NotNull
        public Builder<T> variable(@NotNull String name, @NotNull ParameterType type, @NotNull Function<? super T, String> value) {
            return this.variable(Parameter.builder(name, type).build(), value);
        }

        /**
         * Adds a variable that needs more than a name and a type, for example an {@linkplain Parameter.Builder#example(String) example}, or one that multiple events share.
         *
         * @param definition Should be {@linkplain Parameter.Builder#optional() optional} if the value can be empty.
         * @param value See {@link #variable(String, ParameterType, Function)}.
         */
        @NotNull
        public Builder<T> variable(@NotNull Parameter definition, @NotNull Function<? super T, String> value) {
            String name = definition.getName();
            if (!LocalVariables.isValidName(name)) throw new IllegalArgumentException("The names of variables can only have letters, digits, '_', '-' and '.' in them: '" + name + "'");
            if (this.variables.stream().anyMatch(variable -> variable.definition().getName().equals(name))) throw new IllegalArgumentException("There already is a variable with the name '" + name + "'");
            this.variables.add(new Variable<>(definition, Objects.requireNonNull(value)));
            return this;
        }

        /**
         * Sets who the {@linkplain EventTrigger#getConditions() conditions of users} are about when this happens. Only needed for events of servers, like {@code join -> ConditionContext.of(join.player())}. Without it, conditions are about
         * the player in front of the screen.
         */
        @NotNull
        public Builder<T> conditionContext(@NotNull Function<? super T, ConditionContext> conditionContext) {
            this.conditionContext = Objects.requireNonNull(conditionContext);
            return this;
        }

        /**
         * Sets how the event finds out that something happened, see {@link Source}. Events without one depend on other code that calls {@link EventType#fire}.
         */
        @NotNull
        public Builder<T> source(@NotNull Source<T> source) {
            this.source = Objects.requireNonNull(source);
            return this;
        }

        @NotNull
        public EventType<T> build() {
            ConfigurableSettings settings = this.createSettings(List.of(), false, false);
            return new EventType<>(settings, this.variables.stream().map(variable -> localize(variable, settings.localizationKey())).toList(), this.conditionContext, this.source);
        }

        @NotNull
        private static <T> Variable<T> localize(@NotNull Variable<T> variable, @Nullable String localizationKey) {
            Parameter definition = variable.definition();
            if ((localizationKey == null) || (definition.getLocalizationKey() != null)) return variable;
            return new Variable<>(definition.toBuilder().localizationKey(localizationKey + ".variables." + definition.getName()).build(), variable.getter());
        }

    }

}
