package de.keksuccino.persephone.condition;

import org.jetbrains.annotations.NotNull;

/**
 * What checking a {@link ConditionNode} found out.
 */
public enum ConditionResult {

    MET,
    NOT_MET,
    /**
     * There was nothing to check, because the condition comes from a mod that isn't installed, or because the group is empty. Groups ignore it, and if nothing else is left, the whole thing counts as met. So nobody loses
     * something only because a mod is missing.
     */
    SKIPPED;

    /**
     * {@link #MET} or {@link #NOT_MET}.
     */
    @NotNull
    public static ConditionResult of(boolean met) {
        return met ? MET : NOT_MET;
    }

}
