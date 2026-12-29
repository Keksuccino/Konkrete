package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.KeyValueListFormat;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.TextKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Returns the result of the first case that is the same as the value. Cases look like {@code 1:first,2:second}. Results can have a colon in them, but no comma.
 */
public final class SwitchCasePlaceholder extends BuiltInPlaceholder {

    private static final Parameter VALUE = Parameter.builder("value", ParameterType.TEXT).defaultValue("1").build();
    private static final Parameter CASES = Parameter.builder("cases", ParameterType.KEY_VALUE_LIST).listFormat(new KeyValueListFormat(",", ":")).defaultValue("1:first case,2:second case,3:third case").build();
    private static final Parameter DEFAULT = Parameter.builder("default", ParameterType.TEXT).textKind(TextKind.FORMATTING_CODES).defaultValue("default case").optional().build();

    public SwitchCasePlaceholder() {
        super("switch_case", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, VALUE, CASES, DEFAULT);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String value = dps.getValue(VALUE);
        String cases = dps.getValue(CASES);
        if ((value == null) || (cases == null)) return this.fail(dps, "This placeholder needs a value and cases");
        String result = CASES.getListFormat().find(cases, value);
        // Without a default, the placeholder stays in the text
        return (result != null) ? result : dps.getValue(DEFAULT);
    }

}
