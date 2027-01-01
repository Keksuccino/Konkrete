package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.event.EventRegistry;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Registers all events of Persephone. They only exist on the client, because they are about the player in front of the screen and what their game knows.
 */
@ApiStatus.Internal
public final class ClientEvents {

    private static final String KEY_PREFIX = "persephone.events.";

    private ClientEvents() {
    }

    /**
     * Gets called by Persephone while the game starts.
     */
    public static void registerAll() {
        InputEvents.registerAll();
        ScreenEvents.registerAll();
        GameEvents.registerAll();
        ChatEvents.registerAll();
        AudioEvents.registerAll();
        SessionEvents.registerAll();
        PlayerEvents.registerAll();
        MovementEvents.registerAll();
        BlockEvents.registerAll();
        ItemEvents.registerAll();
        EntityEvents.registerAll();
        SightEvents.registerAll();
        PlaceEvents.registerAll();
        RaidEvents.registerAll();
    }

    /**
     * Starts one of Persephone's own events. Its localization key always is {@code persephone.events.} and the identifier.
     */
    @NotNull
    static <T> EventType.Builder<T> builder(@NotNull String id, @NotNull Category category, @NotNull Availability availability) {
        return EventType.<T>builder(id, availability).category(category).localizationKey(KEY_PREFIX + id);
    }

    static void register(@NotNull EventType<?>... events) {
        for (EventType<?> event : events) EventRegistry.register(Persephone.MOD_ID, event);
    }

}
