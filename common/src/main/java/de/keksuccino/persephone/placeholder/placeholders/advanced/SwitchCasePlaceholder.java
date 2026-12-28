package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Returns the result of the first case that is the same as the value. Cases look like {@code 1:first,2:second}. Results can have a colon in them, but no comma.
 */
public final class SwitchCasePlaceholder extends BuiltInPlaceholder {

    private static final String VALUE = "value";
    private static final String CASES = "cases";
    private static final String DEFAULT = "default";

    public SwitchCasePlaceholder() {
        super("switch_case", PlaceholderCategory.ADVANCED, VALUE, "1", CASES, "1:first case,2:second case,3:third case", DEFAULT, "default case");
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String value = dps.getValue(VALUE);
        String cases = dps.getValue(CASES);
        if ((value == null) || (cases == null)) return this.fail(dps, "This placeholder needs a value and cases");
        int start = 0;
        while (start < cases.length()) {
            int end = cases.indexOf(',', start);
            if (end < 0) end = cases.length();
            int colon = cases.indexOf(':', start, end);
            if ((colon >= 0) && cases.substring(start, colon).trim().equals(value)) return cases.substring(colon + 1, end).trim();
            start = end + 1;
        }
        return dps.getValue(DEFAULT);
    }

}
