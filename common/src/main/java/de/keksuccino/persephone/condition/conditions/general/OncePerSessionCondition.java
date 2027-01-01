package de.keksuccino.persephone.condition.conditions.general;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.conditions.BuiltInCondition;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Is only met the first time it gets checked after the game got started. Every instance counts on its own, and copies of an instance count as the same one. On servers, it's once for all players together.
 */
@ApiStatus.Internal
public final class OncePerSessionCondition extends BuiltInCondition {

    /**
     * The identifiers of all instances that were met already. None of them can get removed to save memory, because its instance would be met again. Never put the instances themselves in here, because they would stay in memory.
     */
    private final Set<String> metInstances = ConcurrentHashMap.newKeySet();

    public OncePerSessionCondition() {
        super("once_per_session", Category.ADVANCED, Availability.EVERYWHERE);
    }

    /**
     * Never met without an instance, because there is nothing that could be remembered then.
     */
    @Override
    public boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        ConditionInstance instance = context.getInstance();
        // If multiple threads check the same instance at the same time, it's only met in one of them
        return (instance != null) && this.metInstances.add(instance.getIdentifier());
    }

    @Override
    public boolean hasSideEffects() {
        return true;
    }

    /**
     * Forgets everything, so all instances are met one more time.
     */
    public void reset() {
        this.metInstances.clear();
    }

}
