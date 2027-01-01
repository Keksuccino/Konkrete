package de.keksuccino.persephone.event;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.keksuccino.persephone.condition.ConditionGroup;
import de.keksuccino.persephone.condition.ConditionNode;
import de.keksuccino.persephone.json.JsonCodecs;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.registry.DescribableRegistry;
import de.keksuccino.persephone.text.Translations;
import de.keksuccino.persephone.util.CodecUtils;
import de.keksuccino.persephone.util.ReportingMapCodec;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * An event that someone picked for their setup, together with conditions that have to be met when it happens. The code around it decides what happens then, for example run a script or play an animation.
 *
 * <pre>{@code
 * EventTrigger trigger = EventTrigger.of(BlockEvents.BROKEN).withConditions(Conditions.isText("$$block_key", TextComparison.EQUALS, "minecraft:stone"));
 *
 * EventType.Listener listener = trigger.listen(context -> {
 *     String text = PlaceholderParser.replacePlaceholders("Broke $$block_key at $$block_pos_y", context.getVariables(), false);
 *     this.showText(text);
 * });
 * // Later, when it's not needed anymore
 * listener.remove();
 * // Saving and loading
 * String json = trigger.toJson();
 * EventTrigger loaded = EventTrigger.fromJson(json);
 * }</pre>
 *
 * <p>Code that always wants the same event doesn't need this, because {@link EventType#listen} is shorter and has typed data.</p>
 *
 * <p>If the event belongs to a mod that isn't installed, the trigger keeps everything it knows, so saving it loses nothing, and it works again as soon as the mod is back. Until then, it never runs anything.</p>
 *
 * <p>Triggers never change, so they work in every thread. Methods like {@link #withConditions} return a new one, which still has the same {@linkplain #getIdentifier() identifier}. Listeners of the old one stay as they are, so listen
 * to the new one, and then remove them. In this order, the event always has a listener. Without one, a lot of events forget what was the case before, and miss a change that happens right then.</p>
 */
public final class EventTrigger {

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Reads and writes triggers as JSON, NBT and so on, also as a part of bigger codecs:
     * <pre>{@code
     * {
     *   "event": "block_broken",
     *   "conditions": { "conditions": [ { "condition": "is_raining" } ] }
     * }
     * }</pre>
     *
     * <ul>
     *     <li>{@code conditions} can have everything that {@link ConditionGroup#CODEC} reads, and doesn't have to exist.</li>
     *     <li>{@code name} is the {@link #getName()}, and doesn't have to exist.</li>
     *     <li>{@code mod} is the mod that the event belongs to, see {@link #getModId()}. It's only needed to tell people what's missing, so nobody has to write it by hand.</li>
     *     <li>{@code id} is the {@link #getIdentifier()}. Without it, the trigger gets a new one every time the file gets loaded.</li>
     * </ul>
     *
     * <p>Instead of all that, there can also be only the identifier of the event as a text. Saving always writes the long version. Unknown fields get ignored with a warning in the log.</p>
     *
     * <p>For a list of triggers, use {@code EventTrigger.CODEC.listOf()}, for example with {@link JsonCodecs}. A trigger with a mistake never gets read partly, because without its conditions, it would run all the time. So
     * {@code resultOrPartial} returns a list with all other triggers.</p>
     */
    public static final Codec<EventTrigger> CODEC = CodecUtils.withoutPartialResults(Codec.withAlternative(new ReportingMapCodec<>("An event trigger", RecordCodecBuilder.<EventTrigger>mapCodec(fields -> fields.group(
            Codec.STRING.fieldOf("event").forGetter(EventTrigger::getEventIdentifier),
            ConditionGroup.CODEC.optionalFieldOf("conditions", ConditionGroup.EMPTY).forGetter(EventTrigger::getConditions),
            Codec.STRING.optionalFieldOf("name").forGetter(trigger -> Optional.ofNullable(trigger.getName())),
            Codec.STRING.optionalFieldOf("mod").forGetter(trigger -> Optional.ofNullable(trigger.getModId())),
            Codec.STRING.optionalFieldOf("id").forGetter(trigger -> Optional.of(trigger.getIdentifier()))
    ).apply(fields, (event, conditions, name, mod, id) -> new EventTrigger(id.orElse(null), event, null, mod.orElse(null), name.orElse(null), conditions)))).codec(), Codec.STRING, EventTrigger::of));

    /**
     * Saves triggers as JSON in a {@link de.keksuccino.persephone.properties.Property}. If the JSON is broken, that gets logged, and the property keeps its default value.
     */
    public static final PropertyCodec<EventTrigger> PROPERTY_CODEC = JsonCodecs.createPropertyCodec(CODEC, "event trigger");

    /**
     * Everything that listens with a trigger right now. Accessing it needs a lock on it.
     *
     * <p><b>Fragile:</b> Nothing may connect or disconnect a listener while holding this lock. That starts and stops sources of events, and these can listen with triggers too, so two threads could wait for each other forever.</p>
     */
    private static final Set<TriggerListener> LISTENERS = new LinkedHashSet<>();

    private final String identifier;
    private final String eventIdentifier;
    /** If the code that created the trigger had the event itself. Then it's always this one, no matter what is registered. */
    @Nullable
    private final EventType<?> knownEvent;
    @Nullable
    private final String modId;
    @Nullable
    private final String name;
    private final ConditionGroup conditions;

    /**
     * @param identifier NULL creates a new one.
     */
    private EventTrigger(@Nullable String identifier, @NotNull String eventIdentifier, @Nullable EventType<?> knownEvent, @Nullable String modId, @Nullable String name, @NotNull ConditionGroup conditions) {
        this.identifier = (identifier != null) ? identifier : UUID.randomUUID().toString();
        this.eventIdentifier = Objects.requireNonNull(eventIdentifier);
        this.knownEvent = knownEvent;
        this.modId = modId;
        this.name = ((name != null) && !name.isBlank()) ? name : null;
        this.conditions = Objects.requireNonNull(conditions);
    }

    // ---------------------------------------- Creating ----------------------------------------

    @NotNull
    public static EventTrigger of(@NotNull EventType<?> event) {
        return new EventTrigger(null, event.getIdentifier(), event, null, null, ConditionGroup.EMPTY);
    }

    /**
     * For events that the code can't access, for example because they come from a mod that doesn't have to be installed.
     *
     * @param eventIdentifier The identifier of an {@link EventType}. It can get registered later.
     */
    @NotNull
    public static EventTrigger of(@NotNull String eventIdentifier) {
        return new EventTrigger(null, eventIdentifier, null, null, null, ConditionGroup.EMPTY);
    }

    // ---------------------------------------- Listening ----------------------------------------

    /**
     * Runs the action every time the event happens and the conditions are met, in the thread that the event happens in. If the event isn't registered yet, this starts as soon as it is.
     *
     * <p>Like with {@link EventType#listen}, a lot of events only cost performance while someone listens to them. So it's best to have no listener for setups that are turned off.</p>
     *
     * <p>The conditions get checked with a {@link FreshValuesScope}, so they always see what the event changed. If the action replaces placeholders in a text that only gets shown once, like a chat message, it should do the same. Without
     * that, the text can have a cached value from right before the event in it.</p>
     *
     * @return Needed to remove the listener again. It runs until {@link EventType.Listener#remove()} gets called, no matter which screen or world is open.
     */
    @NotNull
    public EventType.Listener listen(@NotNull Consumer<? super EventContext<?>> action) {
        TriggerListener listener = new TriggerListener(this, Objects.requireNonNull(action));
        // In this order, no registration gets lost: it's either already there when the listener connects, or it finds the listener
        synchronized (LISTENERS) {
            LISTENERS.add(listener);
        }
        listener.connect();
        if (this.getEvent() == null) LOGGER.warn("[PERSEPHONE] Something listens to the event '{}', but there is no such event yet. {}", this.eventIdentifier, (this.modId != null) ? ("It belongs to the mod '" + this.modId + "'.") : "Maybe a mod is missing.");
        return listener;
    }

    /**
     * Connects everything with the new event that waited for it.
     */
    static void onEventRegistered() {
        List<TriggerListener> listeners;
        synchronized (LISTENERS) {
            listeners = List.copyOf(LISTENERS);
        }
        for (TriggerListener listener : listeners) listener.connect();
    }

    // ---------------------------------------- Event ----------------------------------------

    /**
     * Stays the same after changing, saving and loading the trigger. Only {@link #duplicate()} creates a new one.
     *
     * @return A random one, unless the file has its own.
     */
    @NotNull
    public String getIdentifier() {
        return this.identifier;
    }

    /**
     * Only for triggers from other file formats that already have an identifier. There must never be two triggers with the same one, so use {@link #duplicate()} for copies.
     *
     * @see #getIdentifier()
     */
    @NotNull
    public EventTrigger withIdentifier(@NotNull String identifier) {
        return new EventTrigger(Objects.requireNonNull(identifier), this.eventIdentifier, this.knownEvent, this.modId, this.name, this.conditions);
    }

    /**
     * @return The {@link EventType#getIdentifier()} of the event. If the event isn't registered, it's the one from the file, which can be a legacy one then.
     */
    @NotNull
    public String getEventIdentifier() {
        EventType<?> event = this.getEvent();
        return (event != null) ? event.getIdentifier() : this.eventIdentifier;
    }

    /**
     * @return NULL if there is no such event, mostly because the mod that it belongs to isn't installed.
     */
    @Nullable
    public EventType<?> getEvent() {
        return (this.knownEvent != null) ? this.knownEvent : EventRegistry.getEvent(this.eventIdentifier);
    }

    /**
     * The mod that the event belongs to, also if it isn't installed, so user interfaces can tell what's missing.
     *
     * @return NULL if the event isn't registered, and the file doesn't tell the mod.
     */
    @Nullable
    public String getModId() {
        DescribableRegistry.Registration<EventType<?>> registration = EventRegistry.getRegistration(this.eventIdentifier);
        // Another event can have the same identifier if nobody registered the known one
        return ((registration != null) && (registration.entry() == this.getEvent())) ? registration.modId() : this.modId;
    }

    /**
     * Tells which mod the event belongs to. This only matters while the event isn't registered.
     *
     * @see #getModId()
     */
    @NotNull
    public EventTrigger withModId(@NotNull String modId) {
        return new EventTrigger(this.identifier, this.eventIdentifier, this.knownEvent, Objects.requireNonNull(modId), this.name, this.conditions);
    }

    /**
     * The variables that everything behind this trigger can use as {@code $$name}, for user interfaces that explain them.
     *
     * @return Empty if the event isn't registered.
     */
    @NotNull
    public List<Parameter> getVariables() {
        EventType<?> event = this.getEvent();
        return (event != null) ? event.getVariables() : List.of();
    }

    // ---------------------------------------- Settings ----------------------------------------

    /**
     * The conditions that have to be met when the event happens. Their values can have the variables of the event in them. An empty group is always met.
     */
    @NotNull
    public ConditionGroup getConditions() {
        return this.conditions;
    }

    /**
     * @param conditions Replaces the ones from before. A single condition becomes a group with only this one.
     * @see #getConditions()
     */
    @NotNull
    public EventTrigger withConditions(@NotNull ConditionNode conditions) {
        ConditionGroup group = (conditions instanceof ConditionGroup conditionGroup) ? conditionGroup : ConditionGroup.allOf(conditions);
        return new EventTrigger(this.identifier, this.eventIdentifier, this.knownEvent, this.modId, this.name, group);
    }

    /**
     * A name that the user gave the trigger, so they find it again. Changes nothing about what it does.
     */
    @Nullable
    public String getName() {
        return this.name;
    }

    /**
     * @param name NULL or a blank text removes the name.
     * @see #getName()
     */
    @NotNull
    public EventTrigger withName(@Nullable String name) {
        return new EventTrigger(this.identifier, this.eventIdentifier, this.knownEvent, this.modId, name, this.conditions);
    }

    /**
     * What lists can show for the trigger: its own name, or the one of the event if it has none.
     */
    @NotNull
    public String getDisplayName() {
        if (this.name != null) return this.name;
        EventType<?> event = this.getEvent();
        return (event != null) ? event.getDisplayName() : Translations.getName(null, this.eventIdentifier);
    }

    // ---------------------------------------- Information ----------------------------------------

    /**
     * Finds everything that could stop the trigger from working like the user expects: a missing event, and all problems of the conditions, see {@link ConditionNode#findProblems()}. Too slow for every frame.
     *
     * <p>User interfaces that want to show a problem next to its condition can ask the {@link #getConditions()} themselves. Names of {@code $$} variables don't get checked, because mods can add some at any time. {@link #getVariables()} has
     * the ones of the event.</p>
     *
     * @return A new list with localized descriptions, empty if everything is fine.
     */
    @NotNull
    public List<Component> findProblems() {
        List<Component> problems = new ArrayList<>();
        if (this.getEvent() == null) problems.add((this.modId != null) ? Component.translatable("persephone.events.problem.unknown_event.with_mod", this.eventIdentifier, this.modId) : Component.translatable("persephone.events.problem.unknown_event", this.eventIdentifier));
        this.conditions.findProblems().forEach(problem -> problems.add(problem.getMessage()));
        return problems;
    }

    /**
     * Creates a copy with new identifiers, also for its conditions. For everything that exists next to the original, for example after copying and pasting it.
     */
    @NotNull
    public EventTrigger duplicate() {
        return new EventTrigger(null, this.eventIdentifier, this.knownEvent, this.modId, this.name, this.conditions.duplicate());
    }

    /**
     * If everything is the same, including the name and all identifiers. Ignores the {@linkplain #getModId() mod}, because that only tells more about the event.
     */
    @Override
    public boolean equals(Object other) {
        return (this == other) || ((other instanceof EventTrigger trigger) && this.identifier.equals(trigger.identifier) && this.getEventIdentifier().equals(trigger.getEventIdentifier()) && Objects.equals(this.name, trigger.name) && this.conditions.equals(trigger.conditions));
    }

    /**
     * Only uses the identifier, because the one of the event can look different after registering it.
     */
    @Override
    public int hashCode() {
        return this.identifier.hashCode();
    }

    @Override
    @NotNull
    public String toString() {
        return this.getEventIdentifier() + (this.conditions.isEmpty() ? "" : (" with " + this.conditions));
    }

    // ---------------------------------------- Saving ----------------------------------------

    /**
     * Writes the trigger as JSON in a single line, see {@link #CODEC}.
     */
    @NotNull
    public String toJson() {
        return JsonCodecs.write(CODEC, this);
    }

    /**
     * Reads a trigger from JSON, see {@link #CODEC}. An event that doesn't exist is no error.
     *
     * @throws IllegalArgumentException If the JSON isn't valid, or if it has something else in it than a trigger.
     */
    @NotNull
    public static EventTrigger fromJson(@NotNull String json) {
        return JsonCodecs.read(CODEC, json, "event trigger");
    }

    /**
     * Listens to the event that the identifier of the trigger leads to right now.
     */
    private static final class TriggerListener implements EventType.Listener {

        private final EventTrigger trigger;
        private final Consumer<? super EventContext<?>> action;
        @Nullable
        private EventType<?> event;
        @Nullable
        private EventType.Listener listener;
        private volatile boolean removed = false;
        private volatile boolean failed = false;

        private TriggerListener(@NotNull EventTrigger trigger, @NotNull Consumer<? super EventContext<?>> action) {
            this.trigger = trigger;
            this.action = action;
        }

        /**
         * Does nothing if the event is still the same. A new event can also take away an identifier that was only a legacy one of the old event.
         */
        private synchronized void connect() {
            EventType<?> current = this.trigger.getEvent();
            if (this.removed || (current == this.event)) return;
            if (this.listener != null) this.listener.remove();
            this.event = current;
            this.listener = (current != null) ? current.listenToContext(this::run) : null;
            // The event can already happen while its source starts, and the action can remove this listener then
            if (this.removed) this.disconnect();
        }

        private synchronized void disconnect() {
            if (this.listener != null) this.listener.remove();
            this.listener = null;
        }

        private void run(@NotNull EventContext<?> context) {
            if (this.removed || !this.areConditionsMet(context)) return;
            try {
                this.action.accept(context);
                this.failed = false;
            } catch (Exception | LinkageError ex) {
                // Not left to the event, because that one can't tell which trigger it was, and times when the conditions weren't met would look like a success
                if (!this.failed) LOGGER.error("[PERSEPHONE] The code behind the trigger '{}' ({}) of the event '{}' failed!", this.trigger.getDisplayName(), this.trigger.identifier, context.getEvent().getIdentifier(), ex);
                this.failed = true;
            }
        }

        private boolean areConditionsMet(@NotNull EventContext<?> context) {
            if (this.trigger.conditions.isEmpty()) return true;
            // Cached placeholders can still have a value from before the event, like the old health of the player, and there is no second chance to check the conditions
            try (FreshValuesScope ignored = FreshValuesScope.enter()) {
                return this.trigger.conditions.isMet(context.getConditionContext());
            }
        }

        @Override
        public void remove() {
            this.removed = true;
            synchronized (LISTENERS) {
                LISTENERS.remove(this);
            }
            this.disconnect();
        }

    }

}
