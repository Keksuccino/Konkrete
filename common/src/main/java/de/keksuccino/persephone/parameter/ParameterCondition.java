package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * Is true while another parameter has one of the given values.
 *
 * @param parameterName The name of the other parameter, which has to belong to the same placeholder, action or whatever has the parameters.
 */
public record ParameterCondition(@NotNull String parameterName, @NotNull List<String> values) {

    public ParameterCondition {
        Objects.requireNonNull(parameterName);
        values = List.copyOf(values);
        if (values.isEmpty()) throw new IllegalArgumentException("A condition needs at least one value");
    }

}
