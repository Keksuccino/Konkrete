package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * A parameter whose value doesn't work, see {@link ParameterList#findProblems}. Only a hint for users, because {@link ParameterValues} mostly returns the default value then.
 */
public record ParameterProblem(@NotNull Parameter parameter, @NotNull Type type) {

    public ParameterProblem {
        Objects.requireNonNull(parameter);
        Objects.requireNonNull(type);
    }

    public enum Type {

        /** The parameter isn't optional, but its value is missing or empty. */
        MISSING,
        /** The value doesn't fit to the parameter, for example because it should be a number. */
        INVALID

    }

}
