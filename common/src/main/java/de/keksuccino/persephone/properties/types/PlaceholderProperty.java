package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.properties.Property;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.UnaryOperator;

/**
 * A property whose value can come from a text with placeholders, which get replaced every time something reads the value.
 */
public abstract class PlaceholderProperty<T> extends Property<T> {

    private static final UnaryOperator<String> REPLACE_PLACEHOLDERS = PlaceholderParser::replacePlaceholders;

    @Nullable
    private UnaryOperator<String> textResolver = REPLACE_PLACEHOLDERS;

    protected PlaceholderProperty(@NotNull String key, @Nullable T defaultValue, @NotNull PropertyCodec<T> codec) {
        super(key, defaultValue, codec);
    }

    /**
     * Replaces how the property turns its text into the final text. Without calling this, {@link PlaceholderParser#replacePlaceholders(String)} does that.
     *
     * @param textResolver runs every time something reads the value, so it has to be fast. NULL turns off placeholders, so the text always stays like it is.
     */
    @NotNull
    public PlaceholderProperty<T> setTextResolver(@Nullable UnaryOperator<String> textResolver) {
        this.textResolver = textResolver;
        return this;
    }

    /**
     * If user interfaces should offer placeholders when a player enters text for this property.
     */
    public final boolean supportsPlaceholders() {
        return this.textResolver != null;
    }

    @NotNull
    protected final String resolveText(@NotNull String text) {
        return (this.textResolver != null) ? this.textResolver.apply(text) : text;
    }

}
