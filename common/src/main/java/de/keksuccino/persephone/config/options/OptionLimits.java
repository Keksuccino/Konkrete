package de.keksuccino.persephone.config.options;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which values an {@link Option} can have, see {@link NumberRange} and {@link AllowedValues}. For everything else, use a lambda: {@code text -> text.isBlank() ? null : text.trim()}
 */
@FunctionalInterface
public interface OptionLimits<T> {

    /**
     * Gets called for every value that gets set or loaded.
     *
     * @return The value itself if it's allowed, the closest allowed one if it isn't, or {@code null} if there is nothing close to it.
     */
    @Nullable
    T limit(@NotNull T value);

}
