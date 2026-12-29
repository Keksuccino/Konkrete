package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * Text that can contain placeholders. {@link #get()} returns the text like the player entered it, {@link #getString()} the one to show.
 */
public class StringProperty extends PlaceholderProperty<String> {

    private boolean multiLine;
    @Nullable
    private Supplier<List<String>> inputSuggestions;

    public StringProperty(@NotNull String key, @Nullable String defaultValue) {
        super(key, defaultValue, PropertyCodec.STRING);
    }

    /**
     * The current text with all placeholders replaced. Doesn't use the default value if the current text is NULL.
     */
    @Nullable
    public String getString() {
        String text = this.get();
        return (text != null) ? this.resolveText(text) : null;
    }

    /**
     * If user interfaces should allow line breaks when a player enters text for this property.
     */
    public final boolean isMultiLine() {
        return this.multiLine;
    }

    /**
     * Lets players enter line breaks in user interfaces. Off by default. The property itself accepts line breaks anyway.
     */
    @NotNull
    public StringProperty setMultiLine(boolean multiLine) {
        this.multiLine = multiLine;
        return this;
    }

    /**
     * Texts that user interfaces should suggest when a player enters text for this property.
     */
    @NotNull
    public final List<String> getInputSuggestions() {
        return (this.inputSuggestions != null) ? this.inputSuggestions.get() : List.of();
    }

    /**
     * Sets texts that user interfaces suggest when a player enters text for this property. Other text is still allowed.
     *
     * @param inputSuggestions gets asked every time an input opens, so the suggestions can change. NULL removes them.
     */
    @NotNull
    public StringProperty setInputSuggestions(@Nullable Supplier<List<String>> inputSuggestions) {
        this.inputSuggestions = inputSuggestions;
        return this;
    }

}
