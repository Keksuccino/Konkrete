package de.keksuccino.persephone.config.options;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Only allows certain values. In a config screen, the player can switch through them in this order.
 */
public record AllowedValues<T>(@NotNull List<T> values) implements OptionLimits<T> {

    public AllowedValues {
        values = List.copyOf(values);
        if (values.isEmpty()) throw new IllegalArgumentException("There has to be at least one allowed value.");
    }

    @Nullable
    @Override
    public T limit(@NotNull T value) {
        return this.values.contains(value) ? value : null;
    }

}
