package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.TextKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Splits a text with a regular expression and returns one of the parts.
 */
public final class SplitTextPlaceholder extends BuiltInPlaceholder {

    private static final Parameter INPUT = Parameter.builder("input", ParameterType.TEXT).textKind(TextKind.FORMATTING_CODES).multiLine().defaultValue("some text").build();
    private static final Parameter REGEX = Parameter.builder("regex", ParameterType.REGEX).defaultValue("e").build();
    private static final Parameter MAX_PARTS = Parameter.builder("max_parts", ParameterType.INTEGER).defaultValue("-1").optional().build();
    private static final Parameter SPLIT_INDEX = Parameter.builder("split_index", ParameterType.INTEGER).min(0).defaultValue("0").build();

    private final PatternCache patterns = new PatternCache();

    public SplitTextPlaceholder() {
        super("split_text", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, INPUT, REGEX, MAX_PARTS, SPLIT_INDEX);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        int maxParts = dps.getInt(MAX_PARTS);
        int index = Objects.requireNonNullElse(dps.tryGetInt(SPLIT_INDEX), -1);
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
