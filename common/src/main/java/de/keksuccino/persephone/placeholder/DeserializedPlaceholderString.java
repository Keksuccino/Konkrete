package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.math.MathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One placeholder of a text with its values, or the example of a placeholder that editors add to a text.
 *
 * <p>The typed getters read a value and return the fallback if it is missing or invalid. Spaces in numbers and booleans get ignored.</p>
 */
public class DeserializedPlaceholderString {

    @NotNull
    public String placeholderIdentifier;
    /** Empty if the placeholder has no values. Values that are missing in the text are missing here too. */
    @NotNull
    public LinkedHashMap<String, String> values = new LinkedHashMap<>();
    /** The placeholder as it stands in the text, or an empty string if it doesn't come from a text. */
    @NotNull
    public String placeholderString;

    /**
     * @param values Get copied. Can be NULL if the placeholder has no values.
     */
    public DeserializedPlaceholderString(@NotNull String placeholderIdentifier, @Nullable Map<String, String> values, @NotNull String placeholderString) {
        this.placeholderIdentifier = Objects.requireNonNull(placeholderIdentifier);
        if (values != null) this.values.putAll(values);
        this.placeholderString = Objects.requireNonNull(placeholderString);
    }

    /**
     * For placeholders that don't come from a text, like the ones of {@link Placeholder#getDefaultPlaceholderString()}.
     *
     * @param values Get copied. Can be NULL if the placeholder has no values.
     */
    @NotNull
    public static DeserializedPlaceholderString build(@NotNull String placeholderIdentifier, @Nullable Map<String, String> values) {
        return new DeserializedPlaceholderString(placeholderIdentifier, values, "");
    }

    /**
     * Like {@link #build(String, Map)}, for example {@code of("random_number", "min", "1", "max", "30")}.
     *
     * @param namesAndValues The name of every value, followed by the value itself.
     */
    @NotNull
    public static DeserializedPlaceholderString of(@NotNull String placeholderIdentifier, @NotNull String... namesAndValues) {
        if ((namesAndValues.length % 2) != 0) throw new IllegalArgumentException("Every value needs a name and a content");
        DeserializedPlaceholderString placeholder = new DeserializedPlaceholderString(placeholderIdentifier, null, "");
        for (int i = 0; i < namesAndValues.length; i += 2) {
            placeholder.values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return placeholder;
    }

    /**
     * @return The value, or NULL if it is missing.
     */
    @Nullable
    public String getValue(@NotNull String name) {
        return this.values.get(name);
    }

    @NotNull
    public String getString(@NotNull String name, @NotNull String fallback) {
        String value = this.values.get(name);
        return (value != null) ? value : fallback;
    }

    public int getInt(@NotNull String name, int fallback) {
        return MathUtils.parseInt(this.getWithoutSpaces(name), fallback);
    }

    public long getLong(@NotNull String name, long fallback) {
        return MathUtils.parseLong(this.getWithoutSpaces(name), fallback);
    }

    /**
     * Also returns the fallback for {@code NaN} and infinite numbers.
     */
    public float getFloat(@NotNull String name, float fallback) {
        return MathUtils.parseFloat(this.getWithoutSpaces(name), fallback);
    }

    /**
     * Also returns the fallback for {@code NaN} and infinite numbers.
     */
    public double getDouble(@NotNull String name, double fallback) {
        return MathUtils.parseDouble(this.getWithoutSpaces(name), fallback);
    }

    /**
     * Only {@code true} and {@code false} are valid, in upper or lower case.
     */
    public boolean getBoolean(@NotNull String name, boolean fallback) {
        String value = this.getWithoutSpaces(name);
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        return fallback;
    }

    @Nullable
    private String getWithoutSpaces(@NotNull String name) {
        String value = this.values.get(name);
        return (value != null) ? value.replace(" ", "") : null;
    }

    /**
     * Writes the placeholder the way it stands in texts, for example <code>{"placeholder":"random_number","values":{"min":"1","max":"30"}}</code>.
     * Values get written as they are, because the syntax of placeholders needs no escaping for quotes and nested placeholders in values.
     */
    @Override
    @NotNull
    public String toString() {
        StringBuilder builder = new StringBuilder("{\"placeholder\":\"").append(this.placeholderIdentifier).append('"');
        if (!this.values.isEmpty()) {
            builder.append(",\"values\":{");
            String separator = "";
            for (Map.Entry<String, String> value : this.values.entrySet()) {
                builder.append(separator).append('"').append(value.getKey()).append("\":\"").append(value.getValue()).append('"');
                separator = ",";
            }
            builder.append('}');
        }
        return builder.append('}').toString();
    }

}
