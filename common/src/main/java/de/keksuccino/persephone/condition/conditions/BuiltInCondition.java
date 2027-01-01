package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.condition.LocalizedCondition;
import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * The base of Persephone's own conditions. Their localization key always is {@code persephone.conditions.} and the identifier. Other mods should use {@link LocalizedCondition}.
 */
@ApiStatus.Internal
public abstract class BuiltInCondition extends LocalizedCondition {

    private List<String> legacyIdentifiers = List.of();

    protected BuiltInCondition(@NotNull String id, @NotNull Category category, @NotNull Availability availability, @NotNull Parameter... parameters) {
        super(id, getLocalizationKey(id), category, List.of(availability), parameters);
    }

    /**
     * For conditions that don't need an own class.
     */
    @NotNull
    public static SimpleCondition.Builder builder(@NotNull String id, @NotNull Category category, @NotNull Availability availability, @NotNull BiPredicate<ParameterValues, ConditionContext> check) {
        return SimpleCondition.builder(id, availability, check).category(category).localizationKey(getLocalizationKey(id));
    }

    /**
     * For conditions about the player that don't need an own class, see {@link SimpleCondition#forPlayer(String, Predicate)}.
     */
    @NotNull
    public static SimpleCondition.Builder playerBuilder(@NotNull String id, @NotNull Predicate<Player> check) {
        return SimpleCondition.forPlayer(id, check).localizationKey(getLocalizationKey(id));
    }

    /**
     * For conditions about the player with parameters, see {@link SimpleCondition#forPlayer(String, BiPredicate)}.
     */
    @NotNull
    public static SimpleCondition.Builder playerBuilder(@NotNull String id, @NotNull BiPredicate<Player, ParameterValues> check) {
        return SimpleCondition.forPlayer(id, check).localizationKey(getLocalizationKey(id));
    }

    @NotNull
    private static String getLocalizationKey(@NotNull String id) {
        return "persephone.conditions." + id;
    }

    public static void register(@NotNull Condition condition) {
        ConditionRegistry.register(Persephone.MOD_ID, condition);
    }

    /**
     * Creates an instance of one of Persephone's own conditions. Always knows its mod, so conditions that only exist on the client are never met on dedicated servers, and don't get ignored there.
     */
    @NotNull
    static ConditionInstance createInstance(@NotNull String id, @NotNull String... namesAndValues) {
        return ConditionInstance.of(id, namesAndValues).withModId(Persephone.MOD_ID);
    }

    /**
     * Only works before the condition gets registered.
     *
     * @see #getLegacyIdentifiers()
     */
    @NotNull
    public final BuiltInCondition withLegacyIdentifiers(@NotNull String... identifiers) {
        this.legacyIdentifiers = List.of(identifiers);
        return this;
    }

    @Override
    @NotNull
    public final List<String> getLegacyIdentifiers() {
        return this.legacyIdentifiers;
    }

}
