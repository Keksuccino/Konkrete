package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * Everything that someone told a {@link DescribableBuilder}. Classes that get created by such a builder keep it and return the values in the methods of {@link Describable} and {@link Configurable}.
 *
 * @param parameters Already have their localization keys.
 * @param displayName Gets asked every time, so the name follows the language of the game.
 * @param description Returns NULL if there is none.
 */
@ApiStatus.Internal
public record ConfigurableSettings(@NotNull String id, @NotNull List<Availability> availability, @NotNull List<Parameter> parameters, @NotNull List<String> legacyIdentifiers, @Nullable String localizationKey, @NotNull Supplier<String> displayName, @NotNull Supplier<String> description, @NotNull Category category, @Nullable String successor, boolean mainThreadOnly, boolean clientOnly) {

    public ConfigurableSettings {
        availability = List.copyOf(availability);
        parameters = List.copyOf(parameters);
        legacyIdentifiers = List.copyOf(legacyIdentifiers);
    }

}
