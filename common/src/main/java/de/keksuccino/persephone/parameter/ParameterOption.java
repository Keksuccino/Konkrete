package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * One of the values of a {@link ParameterType#CHOICE}.
 *
 * @param value What stands in the text. If it has to change one day, the old one has to become one of the aliases.
 * @param aliases Other values that mean the same and still work, but that editors don't offer.
 */
public record ParameterOption(@NotNull String value, @NotNull List<String> aliases) {

    public ParameterOption {
        Objects.requireNonNull(value);
        aliases = List.copyOf(aliases);
    }

    /**
     * Ignores upper and lower case.
     */
    boolean matches(@NotNull String text) {
        if (this.value.equalsIgnoreCase(text)) return true;
        for (String alias : this.aliases) {
            if (alias.equalsIgnoreCase(text)) return true;
        }
        return false;
    }

    /**
     * If this is the option that the current entry of the list means. Ignores upper and lower case.
     */
    boolean matches(@NotNull ListEntryReader entry) {
        if (entry.matches(this.value, true)) return true;
        for (String alias : this.aliases) {
            if (entry.matches(alias, true)) return true;
        }
        return false;
    }

}
