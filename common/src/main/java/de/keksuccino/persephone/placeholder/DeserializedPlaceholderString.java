package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.ParameterValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.Objects;

/**
 * A single placeholder with its identifier and the values of its parameters. There are two uses for it:
 *
 * <ul>
 *     <li>{@link Placeholder#getReplacementFor} gets one for the placeholder in the text. The getters of {@link ParameterValues} read its values, for example {@code dps.getString(PLAYER)}.
 *     Placeholders in the values are already replaced.</li>
 *     <li>Code that has to write a placeholder into a text creates one, and {@link #toString()} returns the text:</li>
 * </ul>
 * <pre>{@code
 * // {"placeholder":"random_number","params":{"min":"1","max":"30"}}
 * String text = DeserializedPlaceholderString.of("random_number", "min", "1", "max", "30").toString();
 * }</pre>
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
     * Creates a placeholder that doesn't come from a text, for example {@code of("random_number", "min", "1", "max", "30")}. {@link #toString()} returns the text for it.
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
     *
     * <p>Values get written exactly as they are. Nested placeholders and texts like {@code say "hi"} work that way, but some values break the placeholder, so it doesn't get replaced or gets wrong
     * values:</p>
     * <ul>
     *     <li>Values with a single quote, like {@code 5" tall}</li>
     *     <li>Values with a single brace between two quotes</li>
     *     <li>Values with a backslash at the end, like {@code C:\}</li>
     *     <li>A value with only an opening brace, if a later value has only a closing one</li>
     * </ul>
     *
     * <p><b>Escape values that other people wrote</b> with {@link de.keksuccino.persephone.text.TextEscaper#escape(String, String) TextEscaper.escape(value, "\"$")}, because they could add own
     * placeholders otherwise. This also makes all values from the list work, except for the braces in two values. But the backslashes stay in the value, and nested placeholders in it don't get
     * replaced anymore. It isn't safe for placeholders that remove backslashes, like {@code json}.</p>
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
