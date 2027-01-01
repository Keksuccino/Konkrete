package de.keksuccino.persephone.condition;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Something that can get checked: a single {@link ConditionInstance}, or a {@link ConditionGroup} of them. Nodes never change, so all methods that change something return a new one.
 */
public sealed interface ConditionNode permits ConditionGroup, ConditionInstance {

    /**
     * Checks this for the player in front of the screen, see {@link ConditionContext#DEFAULT}. Dedicated servers need {@link #isMet(ConditionContext)} with one of their players for most conditions.
     *
     * @return Also true if there was nothing to check, see {@link ConditionResult#SKIPPED}.
     */
    default boolean isMet() {
        return this.isMet(ConditionContext.DEFAULT);
    }

    /**
     * Checks this for the player and the level of the context. Never throws exceptions, conditions that fail count as not met.
     *
     * @return Also true if there was nothing to check, see {@link ConditionResult#SKIPPED}.
     */
    default boolean isMet(@NotNull ConditionContext context) {
        return this.check(context) != ConditionResult.NOT_MET;
    }

    /**
     * Like {@link #isMet(ConditionContext)}, but also tells if there was nothing to check.
     */
    @NotNull
    ConditionResult check(@NotNull ConditionContext context);

    /**
     * If checking this could change something, see {@link Condition#hasSideEffects()}.
     */
    boolean hasSideEffects();

    /**
     * Finds everything that could stop conditions from working like the user expects, for example missing mods and wrong values. Too slow for every frame.
     *
     * @return A new list, empty if everything is fine.
     */
    @NotNull
    List<ConditionProblem> findProblems();

    /**
     * If both have the same conditions with the same values in the same order. Unlike {@code equals}, this ignores the identifiers of instances and the names of groups.
     * A missing value and the default value written out count as different.
     */
    boolean hasSameContent(@NotNull ConditionNode other);

    /**
     * Creates a copy with new {@linkplain ConditionInstance#getIdentifier() identifiers}, for everything that exists next to the original, for example after copying and pasting it.
     */
    @NotNull
    ConditionNode duplicate();

}
