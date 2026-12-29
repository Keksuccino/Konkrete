package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Escapes everything in a text that would break the syntax of placeholders or JSON.
 */
public final class StringifyPlaceholder extends BuiltInPlaceholder {

    private static final Parameter TEXT = SharedParameters.text("text to stringify");

    public StringifyPlaceholder() {
        super("stringify", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, TEXT);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(TEXT);
        if (text == null) return null;
        // Escaping comes last, so everything the text turns into has to be there already
        return PlaceholderParser.replacePlaceholders(text).replace("\"", "\\\"").replace("{", "\\{").replace("}", "\\}");
    }

}
