package de.keksuccino.persephone.event;

import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.DescribableRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;

/**
 * All events of all mods that users can pick for their setups. Everything that lets users react to events can use all of them, no matter which mod they belong to.
 *
 * <p>Persephone's own events only exist on the client, so dedicated servers only have the ones that other mods register there.</p>
 */
public final class EventRegistry {

    private static final DescribableRegistry<EventType<?>> REGISTRY = new DescribableRegistry<>("event");

    private EventRegistry() {
    }

    /**
     * Makes an event usable in the setups of users. Call this once for every event while the game starts, for example in the initializer of your mod.
     *
     * <ul>
     *     <li><b>Never register events that use classes of the client on dedicated servers</b>, because these crash as soon as they load such a class.</li>
     *     <li>Events stay registered until the game closes, so they can't get removed or replaced.</li>
     *     <li>{@link EventTrigger}s that already listen find the new event too.</li>
     * </ul>
     *
     * @param modId The mod that adds the event.
     * @throws IllegalArgumentException If the identifier has characters that aren't allowed.
     * @throws IllegalStateException If there already is an event with the same identifier.
     */
    public static void register(@NotNull String modId, @NotNull EventType<?> event) {
        REGISTRY.register(modId, event);
        EventTrigger.onEventRegistered();
    }

    /**
     * @return A new list with all events, in the order they got registered.
     */
    @NotNull
    public static List<EventType<?>> getEvents() {
        return REGISTRY.getAll();
    }

    /**
     * Collects all events for a list where someone can pick one.
     *
     * @return Categories and events are sorted by their name in the current language, with {@link Category#OTHER} at the end.
     */
    @NotNull
    public static Map<Category, List<EventType<?>>> getEventsByCategory() {
        return REGISTRY.getByCategory();
    }

    /**
     * @return The event with that identifier or, if there is none, the first registered one that has it as {@linkplain EventType#getLegacyIdentifiers() legacy identifier}.
     */
    @Nullable
    public static EventType<?> getEvent(@Nullable String identifier) {
        return REGISTRY.get(identifier);
    }

    /**
     * @return Everything the registry knows about the event that {@link #getEvent(String)} finds, like the mod that added it.
     */
    @Nullable
    public static DescribableRegistry.Registration<EventType<?>> getRegistration(@Nullable String identifier) {
        return REGISTRY.getRegistration(identifier);
    }

    /**
     * Finds the events that have a variable with this name. In the setups of these events, {@code $$name} always means the variable of the event, so user interfaces should warn people who want to give their own variable the same name. Too
     * slow for every frame.
     *
     * @param name Without the {@code $$}.
     * @return A new list, mostly empty.
     */
    @NotNull
    public static List<EventType<?>> findEventsWithVariable(@NotNull String name) {
        List<EventType<?>> events = getEvents();
        events.removeIf(event -> event.getVariables().stream().noneMatch(variable -> variable.getName().equals(name)));
        return events;
    }

}
