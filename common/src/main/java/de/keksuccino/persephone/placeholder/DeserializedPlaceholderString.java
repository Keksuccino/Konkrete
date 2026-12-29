package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.ParameterValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.Objects;

/**
 * One placeholder of a text with the values of its parameters, or a new one that an editor adds to a text. The getters of {@link ParameterValues} read the values.
 */
public class DeserializedPlaceholderString extends ParameterValues {

    /** The way it stands in the text, so it can also be one of the {@link Placeholder#getLegacyIdentifiers()}. */
    @NotNull
    public String placeholderIdentifier;
    /** The placeholder as it stands in the text, or an empty string if it doesn't come from a text. */
    @NotNull
    public String placeholderString;

    /**
     * @param params Get copied. Can be NULL if the placeholder has no parameters.
     */
    public DeserializedPlaceholderString(@NotNull String placeholderIdentifier, @Nullable Map<String, String> params, @NotNull String placeholderString) {
        this.placeholderIdentifier = Objects.requireNonNull(placeholderIdentifier);
        if (params != null) this.params.putAll(params);
        this.placeholderString = Objects.requireNonNull(placeholderString);
    }

    /**
     * For placeholders that don't come from a text, like the ones of {@link Placeholder#getDefaultPlaceholderString()}.
     *
     * @param params Get copied. Can be NULL if the placeholder has no parameters.
     */
    @NotNull
    public static DeserializedPlaceholderString build(@NotNull String placeholderIdentifier, @Nullable Map<String, String> params) {
        return new DeserializedPlaceholderString(placeholderIdentifier, params, "");
    }

    /**
     * Like {@link #build(String, Map)}, for example {@code of("random_number", "min", "1", "max", "30")}.
     *
     * @param namesAndValues The name of every parameter, followed by its value.
     */
    @NotNull
    public static DeserializedPlaceholderString of(@NotNull String placeholderIdentifier, @NotNull String... namesAndValues) {
        if ((namesAndValues.length % 2) != 0) throw new IllegalArgumentException("Every parameter needs a name and a value");
        DeserializedPlaceholderString placeholder = new DeserializedPlaceholderString(placeholderIdentifier, null, "");
        for (int i = 0; i < namesAndValues.length; i += 2) {
            placeholder.params.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return placeholder;
    }

    /**
     * Writes the placeholder the way it stands in texts, for example <code>{"placeholder":"random_number","params":{"min":"1","max":"30"}}</code>.
     * Values get written as they are, because the syntax of placeholders needs no escaping for quotes and nested placeholders in values.
     */
    @Override
    @NotNull
    public String toString() {
        StringBuilder builder = new StringBuilder("{\"placeholder\":\"").append(this.placeholderIdentifier).append('"');
        if (!this.params.isEmpty()) {
            builder.append(",\"params\":{");
            String separator = "";
            for (Map.Entry<String, String> parameter : this.params.entrySet()) {
                builder.append(separator).append('"').append(parameter.getKey()).append("\":\"").append(parameter.getValue()).append('"');
                separator = ",";
            }
            builder.append('}');
        }
        return builder.append('}').toString();
    }

}
