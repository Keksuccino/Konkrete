package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.Property;
import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.properties.PropertySnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A property that has either a normal value or a text a player entered instead, for example a number that comes from a placeholder:
 *
 * <pre>{@code
 * IntegerProperty width = new IntegerProperty("width", 100);
 * width.setManualInput("{\"placeholder\":\"mymod_panel_width\"}");
 * int currentWidth = width.getInteger();
 * }</pre>
 *
 * <p>The text gets read again every time something asks for the value. As long as it is no valid value, the property returns its normal value, but keeps the text.
 * The {@link #setSetProcessor set processor} and {@link #setGetProcessor get processor} never see values that come from the text, so limit these ones where you use them.</p>
 */
public class ManualInputProperty<T> extends PlaceholderProperty<T> {

    /** Can be empty after loading an empty value, which then gets saved as an empty value again. */
    @Nullable
    private String manualInput;
    @Nullable
    private ParsedInput<T> lastParsedInput;

    /**
     * @param codec has to return NULL for text that is no valid value. When the property gets loaded, such a text becomes the manual input.
     */
    public ManualInputProperty(@NotNull String key, @Nullable T defaultValue, @NotNull PropertyCodec<T> codec) {
        super(key, defaultValue, codec);
    }

    /**
     * Reads a text a player entered, after its placeholders got replaced. Has to return the same value for the same text every time, because the last one gets remembered.
     *
     * @return NULL if the text is no valid value
     */
    @Nullable
    protected T parseInput(@NotNull String text) {
        return this.getCodec().decode(text);
    }

    @Override
    @Nullable
    public T get() {
        T value = this.readManualInput();
        return (value != null) ? value : super.get();
    }

    @Nullable
    private T readManualInput() {
        if (this.manualInput == null) return null;
        String text = this.resolveText(this.manualInput);
        ParsedInput<T> parsed = this.lastParsedInput;
        if ((parsed == null) || !parsed.text().equals(text)) {
            parsed = new ParsedInput<>(text, this.parseInput(text));
            this.lastParsedInput = parsed;
        }
        return parsed.value();
    }

    /**
     * Sets a normal value and removes the {@link #setManualInput(String) manual input}, because the property only uses one of them. Calls the listeners, but doesn't write anything into a file.
     *
     * @param value see {@link Property#set(Object)}
     */
    @Override
    @NotNull
    public Property<T> set(@Nullable T value) {
        this.store(this.processSet(value), null);
        return this;
    }

    private void store(@Nullable T value, @Nullable String manualInput) {
        this.change(() -> {
            this.storeValue(value);
            this.manualInput = manualInput;
        });
    }

    /**
     * The text a player entered, with its placeholders, or NULL if the property has a normal value.
     */
    @Nullable
    public final String getManualInput() {
        return this.manualInput;
    }

    public final boolean hasManualInput() {
        return (this.manualInput != null) && !this.manualInput.isEmpty();
    }

    /**
     * Sets the text a player entered, which can have placeholders. As long as it's a valid value, the property uses it instead of its normal value. The normal value stays stored, so the property can
     * go back to it.
     *
     * @param manualInput NULL or an empty text removes the manual input
     */
    @NotNull
    public ManualInputProperty<T> setManualInput(@Nullable String manualInput) {
        this.change(() -> this.manualInput = emptyToNull(manualInput));
        return this;
    }

    /**
     * The text to show in an input field: the manual input with its placeholders, or the normal value. It is only NULL if there is no value at all.
     */
    @Nullable
    public String getInputText() {
        return (this.manualInput != null) ? this.manualInput : this.getNormalValueAsString();
    }

    /**
     * Same as {@link #getInputText()}, but with all placeholders replaced. This is not always a valid value.
     */
    @Nullable
    public String getAsString() {
        return (this.manualInput != null) ? this.resolveText(this.manualInput) : this.getNormalValueAsString();
    }

    @Nullable
    private String getNormalValueAsString() {
        T value = super.get();
        if (value == null) value = this.getDefault();
        return (value != null) ? this.getCodec().encode(value) : null;
    }

    @Override
    public boolean isDefault() {
        return (this.manualInput == null) && super.isDefault();
    }

    @Override
    @Nullable
    public String getSerializedValue() {
        return (this.manualInput != null) ? this.manualInput : super.getSerializedValue();
    }

    /**
     * Loads a text from {@link #getSerializedValue()}. A valid value becomes the normal value. Every other text becomes the manual input, and the normal value becomes the default one.
     *
     * @param text NULL loads the default value
     */
    @Override
    public void setSerializedValue(@Nullable String text) {
        T value = (text != null) ? this.getCodec().decode(text) : null;
        this.store(this.processSet((value != null) ? value : this.getDefault()), (value == null) ? text : null);
    }

    @Override
    @NotNull
    public PropertySnapshot<T> createSnapshot() {
        return new PropertySnapshot<>(this.getStoredValue(), this.manualInput);
    }

    @Override
    public void applySnapshot(@NotNull PropertySnapshot<T> snapshot) {
        this.store(snapshot.value(), emptyToNull(snapshot.manualInput()));
    }

    @Nullable
    private static String emptyToNull(@Nullable String text) {
        return ((text != null) && text.isEmpty()) ? null : text;
    }

    @Override
    public String toString() {
        return (this.manualInput != null) ? (this.getKey() + "=" + this.manualInput) : super.toString();
    }

    private record ParsedInput<T>(@NotNull String text, @Nullable T value) {
    }

}
