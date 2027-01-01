package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.event.EventRegistry;
import de.keksuccino.persephone.event.EventType;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * All events of Persephone. Events can't get registered twice or removed, so tests always have to use this instead of registering them on their own.
 */
public final class BuiltInEvents {

    private static final List<EventType<?>> EVENTS;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ClientEvents.registerAll();
        EVENTS = EventRegistry.getEvents().stream().filter(event -> Objects.requireNonNull(EventRegistry.getRegistration(event.getIdentifier())).modId().equals(Persephone.MOD_ID)).toList();
    }

    private BuiltInEvents() {
    }

    /**
     * Can get called as often as needed.
     */
    public static void register() {
        // Loading this class already did everything
    }

    @NotNull
    public static List<EventType<?>> getAll() {
        return EVENTS;
    }

}
