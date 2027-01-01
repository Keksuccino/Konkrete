package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.ConditionRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * All conditions of Persephone, also the ones of the client. Conditions can't get registered twice or removed, so tests always have to use this instead of registering them on their own.
 */
public final class BuiltInConditions {

    private static final List<Condition> CONDITIONS;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Conditions.registerAll() asks the mod loader if this is a client, but there is no mod loader in tests
        GeneralConditions.registerAll();
        RealtimeConditions.registerAll();
        PlayerConditions.registerAll();
        WorldConditions.registerAll();
        WindowConditions.registerAll();
        ScreenConditions.registerAll();
        InputConditions.registerAll();
        ServerConditions.registerAll();
        CONDITIONS = ConditionRegistry.getConditions().stream().filter(condition -> Objects.requireNonNull(ConditionRegistry.getRegistration(condition.getIdentifier())).modId().equals(Persephone.MOD_ID)).toList();
    }

    private BuiltInConditions() {
    }

    /**
     * Can get called as often as needed.
     */
    public static void register() {
        // Loading this class already did everything
    }

    @NotNull
    public static List<Condition> getAll() {
        return CONDITIONS;
    }

}
