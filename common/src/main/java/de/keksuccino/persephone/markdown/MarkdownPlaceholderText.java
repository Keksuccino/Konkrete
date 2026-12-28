package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.placeholder.ParsedPlaceholder;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.VariableReferences;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * A text whose placeholders get replaced again in every frame. While none of them has a new value, it always returns the same object, so the renderer doesn't even have to compare the text.
 *
 * <p>The placeholders get watched by replacing all of them in every frame, joined to one text. That text also resolves the {@code $$name} references in their values and outputs, because the parser
 * resolves references after replacing placeholders. References in the text itself get watched through the revision of the variables, which costs one field read per frame. The whole text only gets built
 * again after something changed, by the parser, so everything resolves exactly like everywhere else.</p>
 */
final class MarkdownPlaceholderText implements Supplier<String> {

    private static final char REFERENCE_PREFIX_CHAR = '$';

    private final String text;
    private final String joinedPlaceholders;
    /** If a {@code $$name} reference can start in the text itself, outside of its placeholders. Only then the revision of the variables matters. */
    private final boolean watchesVariables;
    private long variablesRevision = 0L;
    @Nullable
    private String replacedPlaceholders = null;
    @Nullable
    private String result = null;

    MarkdownPlaceholderText(@NotNull String text) {
        this.text = text;
        List<ParsedPlaceholder> placeholders = PlaceholderParser.findPlaceholders(text);
        StringBuilder joined = new StringBuilder();
        for (ParsedPlaceholder placeholder : placeholders) joined.append(placeholder.placeholderString);
        this.joinedPlaceholders = joined.toString();
        this.watchesVariables = canStartReference(text, placeholders);
    }

    /**
     * Checks if a {@code $$name} reference can start in the text itself, outside of its placeholders. That is the case at a {@code $$} outside of the placeholders that has at least
     * one character after it (the name can also come from a placeholder after it), and at a {@code $} right before or after a placeholder,
     * whose output can add the other {@code $}. A {@code $$} can't start in a placeholder and end outside of it, and the other way around,
     * because placeholders start with a brace and end with one.
     *
     * <p>Not covered: a placeholder whose output ends with a whole {@code $$}, with the name of the reference in the text after it.
     * Which outputs end like that is only known after replacing the placeholders, and watching every text that has text after a
     * placeholder would build almost every text with placeholders again on every change of any variable.</p>
     *
     * @param placeholders The placeholders of the text, in the order they are in it.
     */
    private static boolean canStartReference(@NotNull String text, @NotNull List<ParsedPlaceholder> placeholders) {
        int length = text.length();
        int prefixLength = VariableReferences.PREFIX.length();
        // The index of the first placeholder that doesn't end before the current $$, which moves forward with the $$, so this is one pass
        int placeholder = 0;
        int prefixIndex = text.indexOf(VariableReferences.PREFIX);
        while ((prefixIndex >= 0) && ((prefixIndex + prefixLength) < length)) {
            while ((placeholder < placeholders.size()) && (placeholders.get(placeholder).endIndex <= prefixIndex)) placeholder++;
            if ((placeholder == placeholders.size()) || (prefixIndex < placeholders.get(placeholder).startIndex)) return true;
            prefixIndex = text.indexOf(VariableReferences.PREFIX, prefixIndex + 1);
        }
        for (ParsedPlaceholder p : placeholders) {
            if ((p.startIndex > 0) && (text.charAt(p.startIndex - 1) == REFERENCE_PREFIX_CHAR)) return true;
            if ((p.endIndex < length) && (text.charAt(p.endIndex) == REFERENCE_PREFIX_CHAR)) return true;
        }
        return false;
    }

    /**
     * @return The text before anything in it got replaced.
     */
    @NotNull
    String getOriginalText() {
        return this.text;
    }

    @Override
    @NotNull
    public String get() {
        // Read before the text gets parsed, so a variable that changes while it gets parsed makes the next frame parse it again
        long revision = this.watchesVariables ? VariableReferences.getRevision() : 0L;
        // A text without placeholders has nothing that changes on its own, so asking the placeholder parser in every frame would be a waste
        String replaced = this.joinedPlaceholders.isEmpty() ? "" : PlaceholderParser.replacePlaceholdersWithoutLengthLimit(this.joinedPlaceholders, false);
        if ((this.result == null) || (revision != this.variablesRevision) || !replaced.equals(this.replacedPlaceholders)) {
            this.result = PlaceholderParser.replacePlaceholdersWithoutLengthLimit(this.text, true);
            this.replacedPlaceholders = replaced;
            this.variablesRevision = revision;
        }
        return this.result;
    }

}
