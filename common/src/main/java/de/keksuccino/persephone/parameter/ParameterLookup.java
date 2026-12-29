package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * Finds the values that users can pick for a parameter, for example all time zones or the servers of the player. Gets registered in {@link ParameterLookups}.
 */
@FunctionalInterface
public interface ParameterLookup {

    /**
     * Gets called in the main thread every time a list with suggestions opens, so it always has to return what exists right now. Should be fast, because the game waits for it.
     *
     * @return The first entry should be the best one to start with, because it can become the value of new parameters, see {@link Parameter#getInitialValue()}.
     */
    @NotNull
    List<Entry> getEntries();

    /**
     * @param value What ends up in the text.
     * @param displayName What users see. Localized if possible.
     */
    record Entry(@NotNull String value, @NotNull String displayName) {

        public Entry {
            Objects.requireNonNull(value);
            Objects.requireNonNull(displayName);
        }

        @NotNull
        public static Entry of(@NotNull String value) {
            return new Entry(value, value);
        }

    }

}
