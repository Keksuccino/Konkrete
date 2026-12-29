package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.TextKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.UnaryOperator;

/**
 * Converts text to Base64 and back.
 */
public final class Base64Placeholder extends BuiltInPlaceholder {

    private final UnaryOperator<String> converter;

    /**
     * @param converter Throws an {@link IllegalArgumentException} if the text isn't valid.
     */
    private Base64Placeholder(@NotNull String id, @NotNull String defaultText, @NotNull UnaryOperator<String> converter) {
        super(id, Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, SharedParameters.textBuilder(defaultText).textKind(TextKind.PLAIN).legacyNames("value").build());
        this.converter = converter;
    }

    @NotNull
    public static Base64Placeholder encode() {
        return new Base64Placeholder("base64_encode", "text", text -> Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
    }

    @NotNull
    public static Base64Placeholder decode() {
        return new Base64Placeholder("base64_decode", "dGV4dA==", text -> new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8));
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue("text");
        if (text == null) return this.fail(dps, "The text is missing");
        try {
            return this.converter.apply(text);
        } catch (IllegalArgumentException ex) {
            return this.fail(dps, "The text isn't valid Base64");
        }
    }

}
