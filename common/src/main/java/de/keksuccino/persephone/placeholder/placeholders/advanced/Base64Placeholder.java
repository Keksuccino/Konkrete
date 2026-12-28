package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.UnaryOperator;

/**
 * Converts text to Base64 and back.
 */
public final class Base64Placeholder extends BuiltInPlaceholder {

    private static final String TEXT = "text";
    /** Another name for {@link #TEXT}. */
    private static final String VALUE = "value";

    private final UnaryOperator<String> converter;

    /**
     * @param converter Throws an {@link IllegalArgumentException} if the text isn't valid.
     */
    private Base64Placeholder(@NotNull String id, @NotNull String example, @NotNull UnaryOperator<String> converter) {
        super(id, PlaceholderCategory.ADVANCED, TEXT, example, VALUE, null);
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
        String text = dps.getValue(TEXT);
        if (text == null) text = dps.getValue(VALUE);
        if (text == null) return this.fail(dps, "The text is missing");
        try {
            return this.converter.apply(text);
        } catch (IllegalArgumentException ex) {
            return this.fail(dps, "The text isn't valid Base64");
        }
    }

}
