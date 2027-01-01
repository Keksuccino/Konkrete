package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.PlaceholderProblem;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;
import java.util.Objects;

/**
 * Something that could stop a condition from working like the user expects, see {@link ConditionNode#findProblems()}.
 *
 * @param instance The condition with the problem.
 * @param parameterName The name of the affected parameter, or NULL if the problem isn't about one.
 * @param placeholderProblem What's wrong with a placeholder in the value of the parameter. Only for {@link Type#PLACEHOLDER}.
 */
public record ConditionProblem(@NotNull Type type, @NotNull ConditionInstance instance, @Nullable String parameterName, @Nullable PlaceholderProblem placeholderProblem) {

    /**
     * The localized description of the problem.
     */
    @NotNull
    public Component getMessage() {
        if (this.placeholderProblem != null) return this.placeholderProblem.getMessage();
        String key = "persephone.conditions.problem." + this.type.name().toLowerCase(Locale.ROOT);
        Condition condition = this.instance.getCondition();
        if ((condition == null) || (this.parameterName == null)) {
            String modId = this.instance.getModId();
            return (modId != null) ? Component.translatable(key + ".with_mod", this.instance.getConditionIdentifier(), modId) : Component.translatable(key, this.instance.getConditionIdentifier());
        }
        Parameter parameter = ConditionRegistry.getParameters(condition).get(this.parameterName);
        return Component.translatable(key, condition.getDisplayName(), (parameter != null) ? parameter.getDisplayName() : Objects.requireNonNull(this.parameterName));
    }

    public enum Type {

        /** There is no condition with that identifier. The instance gets skipped, or is never met if the mod that it belongs to is installed, see {@link ConditionInstance}. */
        UNKNOWN_CONDITION,
        /** The condition has no parameter with that name, so its value does nothing. Mostly a typo in a file that someone wrote by hand. */
        UNKNOWN_PARAMETER,
        /** A parameter that isn't optional is missing or empty. Only a hint, because a missing one has its default value. */
        MISSING_PARAMETER,
        /** The value doesn't fit to the parameter, for example because it should be a number. Most conditions are never met then. */
        INVALID_PARAMETER,
        /** The value has a placeholder with a problem, see {@link ConditionProblem#placeholderProblem()}. */
        PLACEHOLDER

    }

}
