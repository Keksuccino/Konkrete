package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Removes characters from both ends of a text.
 */
public final class CropTextPlaceholder extends BuiltInPlaceholder {

    private static final String TEXT = "text";
    private static final String REMOVE_FROM_START = "remove_from_start";
    private static final String REMOVE_FROM_END = "remove_from_end";

    public CropTextPlaceholder() {
        super("crop_text", PlaceholderCategory.ADVANCED, TEXT, "some text", REMOVE_FROM_START, "0", REMOVE_FROM_END, "0");
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(TEXT);
        if (text == null) return null;
        int fromStart = Math.max(0, dps.getInt(REMOVE_FROM_START, 0));
        int fromEnd = Math.max(0, dps.getInt(REMOVE_FROM_END, 0));
        return (((long) fromStart + fromEnd) < text.length()) ? text.substring(fromStart, text.length() - fromEnd) : "";
    }

}
