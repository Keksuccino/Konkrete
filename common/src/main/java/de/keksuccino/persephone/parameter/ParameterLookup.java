package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * Finds the values that users can pick for a parameter, for example all time zones or the elements of the current layout. Gets registered in {@link ParameterLookups}.
 */
@FunctionalInterface
public interface ParameterLookup {

    /**
     * Gets called in the main thread every time an editor opens the list, so it always has to return what exists right now. Should be fast, because the game waits for it.
     *
     * @return The first entry should be the best one to start with, because it can become the value of new parameters, see {@link Parameter#getDefaultValue(Object)}.
     */
    @NotNull
    List<Entry> getEntries(@NotNull Context context);

    /**
     * @param parameter The parameter that needs a value. Can have more details about what fits, like {@link Parameter#getElementKinds()}.
     * @param editor Where the value gets used, for example a screen. The mod that has the editor decides what this is. NULL if it is unknown.
     */
    record Context(@NotNull Parameter parameter, @Nullable Object editor) {
    }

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
