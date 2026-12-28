package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;

/**
 * A placeholder that {@link PlaceholderParser#findPlaceholders(String)} found in a text.
 */
public final class ParsedPlaceholder {

    private static final char QUOTE = '"';

    /** The placeholder as it stands in the text, from its opening to its closing brace. */
    @NotNull
    public final String placeholderString;
    /** The index of the opening brace in the text. */
    public final int startIndex;
    /** The index after the closing brace in the text. */
    public final int endIndex;
    /** Relative to the placeholder string. */
    private final int identifierStart;
    @Nullable
    private final String identifier;

    ParsedPlaceholder(@NotNull String placeholderString, int startIndex, int endIndex, int identifierStart) {
        this.placeholderString = placeholderString;
        this.startIndex = startIndex;
        this.endIndex = endIndex;
        this.identifierStart = identifierStart;
        // The identifier is everything between its opening quote and the next quote
        int identifierEnd = placeholderString.indexOf(QUOTE, identifierStart);
        this.identifier = (identifierEnd > identifierStart) ? placeholderString.substring(identifierStart, identifierEnd) : null;
    }

    /**
     * @return The identifier as it stands in the text, which can be an alternative one, or NULL if it is empty.
     */
    @Nullable
    public String getIdentifier() {
        return this.identifier;
    }

    /**
     * @return The placeholder that is registered right now, or NULL if it is unknown.
     */
    @Nullable
    public Placeholder getPlaceholder() {
        return PlaceholderRegistry.getPlaceholder(this.identifier);
    }

    /**
     * Reads the values as they stand in the text, so placeholders in them don't get replaced. Skips values the placeholder doesn't support, and ones without an end.
     *
     * @return A new map with the values by name, or NULL if the placeholder is unknown or its values could not be read.
     */
    @Nullable
    public Map<String, String> getValues() {
        Placeholder placeholder = this.getPlaceholder();
        if (placeholder == null) return null;
        try {
            return PlaceholderValueParser.parseValues(this.placeholderString, this.identifierStart, PlaceholderRegistry.getValueNames(placeholder));
        } catch (Exception ex) {
            PlaceholderEvaluator.logError("[PERSEPHONE] Failed to parse values of placeholder: " + this.placeholderString, ex);
            return null;
        }
    }

    /**
     * Like {@link #getValues()}, but with the positions of the values in the placeholder string.
     */
    void forEachValue(@NotNull List<String> valueNames, @NotNull PlaceholderValueParser.ValueConsumer consumer) {
        PlaceholderValueParser.parseValues(this.placeholderString, this.identifierStart, valueNames, consumer);
    }

    /**
     * Replaces only this placeholder, the same way as if it was in a text, but without processing its replacement any further. So the replacement can contain placeholders again.
     *
     * @return The raw text of the placeholder if it is unknown, can't run in this thread, has values that can't be read, fails or returns NULL.
     */
    @NotNull
    public String getReplacement() {
        Placeholder placeholder = this.getPlaceholder();
        return (placeholder != null) ? PlaceholderEvaluator.replaceParsedPlaceholder(this, placeholder) : this.placeholderString;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        return (other instanceof ParsedPlaceholder placeholder) && (this.startIndex == placeholder.startIndex) && (this.endIndex == placeholder.endIndex) && this.placeholderString.equals(placeholder.placeholderString);
    }

    @Override
    public int hashCode() {
        return (31 * this.placeholderString.hashCode()) + this.startIndex;
    }

    @Override
    public String toString() {
        return this.placeholderString;
    }

}
