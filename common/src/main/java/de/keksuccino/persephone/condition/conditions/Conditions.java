package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.platform.Services;
import org.jetbrains.annotations.ApiStatus;

/**
 * The conditions that Persephone brings with it. {@link de.keksuccino.persephone.condition.ConditionRegistry} has the ones of all mods.
 */
public final class Conditions {

    private Conditions() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    @ApiStatus.Internal
    public static void registerAll() {
        GeneralConditions.registerAll();
        RealtimeConditions.registerAll();
        PlayerConditions.registerAll();
        WorldConditions.registerAll();
        // Dedicated servers must never load the classes behind these
        if (!Services.PLATFORM.isOnClient()) return;
        WindowConditions.registerAll();
        ScreenConditions.registerAll();
        InputConditions.registerAll();
        ServerConditions.registerAll();
    }

    /**
     * Makes all {@code once_per_session} conditions count as never checked, so they are met one more time, for example because the user switched to another profile and everything should behave like after starting the game. It counts for the
     * conditions of all mods.
     */
    public static void resetOncePerSession() {
        GeneralConditions.ONCE_PER_SESSION.reset();
    }

}
