package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Removes characters from both ends of a text.
 */
public final class CropTextPlaceholder extends BuiltInPlaceholder {

    private static final Parameter TEXT = SharedParameters.text("some text");
    private static final Parameter REMOVE_FROM_START = Parameter.builder("remove_from_start", ParameterType.INTEGER).min(0).defaultValue("0").optional().build();
    private static final Parameter REMOVE_FROM_END = Parameter.builder("remove_from_end", ParameterType.INTEGER).min(0).defaultValue("0").optional().build();

    public CropTextPlaceholder() {
        super("crop_text", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, TEXT, REMOVE_FROM_START, REMOVE_FROM_END);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(TEXT);
        if (text == null) return null;
        int fromStart = Math.max(0, dps.getInt(REMOVE_FROM_START));
        int fromEnd = Math.max(0, dps.getInt(REMOVE_FROM_END));
        return (((long) fromStart + fromEnd) < text.length()) ? text.substring(fromStart, text.length() - fromEnd) : "";
    }

}
