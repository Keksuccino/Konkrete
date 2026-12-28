package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.regex.Pattern;

/**
 * Splits a text with a regular expression and returns one of the parts.
 */
public final class SplitTextPlaceholder extends BuiltInPlaceholder {

    private static final String INPUT = "input";
    private static final String REGEX = "regex";
    private static final String MAX_PARTS = "max_parts";
    private static final String SPLIT_INDEX = "split_index";

    private final PatternCache patterns = new PatternCache();

    public SplitTextPlaceholder() {
        super("split_text", PlaceholderCategory.ADVANCED, INPUT, "some text", REGEX, "e", MAX_PARTS, "2", SPLIT_INDEX, "0");
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        int maxParts = dps.getInt(MAX_PARTS, -1);
        int index = dps.getInt(SPLIT_INDEX, -1);
        // The order of the checks matters, because some of them return an empty text, and others keep the placeholder in the text
        if ((maxParts > 0) && (index >= maxParts)) {
            this.logProblem(dps, "The index of the part has to be lower than the maximum number of parts, because it starts at 0", null);
            return "";
        }
        String input = dps.getValue(INPUT);
        String regex = dps.getValue(REGEX);
        if ((input == null) || (regex == null)) return null;
        Pattern pattern = this.patterns.get(regex);
        if (pattern == null) return this.fail(dps, "The regular expression isn't valid");
        // Without a maximum, empty parts at the end get left out
        String[] parts = pattern.split(input, Math.max(0, maxParts));
        if (index >= parts.length) {
            this.logProblem(dps, "There is no part with this index, because the text only has " + parts.length + " parts", null);
            return "";
        }
        return (index >= 0) ? parts[index] : this.fail(dps, "The index of the part can't be negative or missing");
    }

}
