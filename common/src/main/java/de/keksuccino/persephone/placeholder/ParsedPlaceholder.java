package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.ParameterList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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
     * @return The identifier as it stands in the text, which can be a {@linkplain Placeholder#getLegacyIdentifiers() legacy one}, or NULL if it is empty.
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
     * Reads the parameters as they stand in the text, so placeholders in their values don't get replaced. Skips ones the placeholder doesn't support, and ones whose value has no end.
     *
     * @return A new map with the values in the order they have in the text, by the names of their parameters, which never are {@linkplain de.keksuccino.persephone.parameter.Parameter#getLegacyNames() legacy names}, or NULL if the placeholder is unknown or its parameters could not be read.
     */
    @Nullable
    public Map<String, String> getParameters() {
        Placeholder placeholder = this.getPlaceholder();
        if (placeholder == null) return null;
        try {
            return PlaceholderParameterParser.parse(this.placeholderString, this.identifierStart, PlaceholderRegistry.getParameters(placeholder));
        } catch (Exception ex) {
            PlaceholderEvaluator.logError("[PERSEPHONE] Failed to read the parameters of placeholder: " + this.placeholderString, ex);
            return null;
        }
    }

    /**
     * Like {@link #getParameters()}, but with the positions of the values in the placeholder string.
     */
    @NotNull
    Map<String, PlaceholderParameterParser.Position> getParameterPositions(@NotNull ParameterList parameters) {
        return PlaceholderParameterParser.findPositions(this.placeholderString, this.identifierStart, parameters);
    }

    /**
     * Replaces only this placeholder, the same way as if it was in a text, but without processing its replacement any further. So the replacement can contain placeholders again.
     *
     * @return The raw text of the placeholder if it is unknown, can't run in this thread, has parameters that can't be read, fails or returns NULL.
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
