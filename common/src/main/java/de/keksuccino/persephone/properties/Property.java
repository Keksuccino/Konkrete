package de.keksuccino.persephone.properties;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * A setting with a name, a type and a default value that can turn itself into text and back. Objects with many settings collect them in a {@link PropertyHolder}.
 *
 * <pre>{@code
 * StringProperty title = new StringProperty("title", "Hello!");
 * // The range is only for the slider in user interfaces, it doesn't limit the value
 * IntegerProperty width = new IntegerProperty("width", 100, NumericInputBehavior.range(10, 500));
 * CycleProperty<Alignment> alignment = CycleProperty.ofEnum("alignment", Alignment.LEFT);
 *
 * width.set(200);
 * PropertyContainer container = new PropertyContainer("panel");
 * width.serialize(container);
 * }</pre>
 *
 * <p>Properties are for objects that can exist many times, like the elements of a layout. They never save themselves: the owner has to write them into a {@link PropertyContainer}, and the container
 * into a file with {@link PropertiesParser}. For the options of a whole mod, use {@link de.keksuccino.persephone.config.options.ModOptions}, which saves every change on its own and has a config
 * screen. {@link de.keksuccino.persephone.config.JsonConfig} has an overview of all classes for saving something.</p>
 *
 * <p>The classes in {@code properties.types} cover all common types. For everything else, use this class with an own {@link PropertyCodec}, or extend it and override
 * {@link #serialize(PropertyContainer)} and {@link #deserialize(PropertyContainer)} if one line of text isn't enough for a value.</p>
 *
 * <p>Properties have no user interface, but they carry everything one needs: {@link #getLabelKey() a name}, {@link #isValidInput(String) a check for entered text},
 * {@link #isDisabled() if players can change them}, and {@link PropertyAttachment attachments} for everything else. They are not thread-safe.</p>
 */
public class Property<T> implements Cloneable {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String key;
    private final PropertyCodec<T> codec;
    @Nullable
    private T defaultValue;
    @Nullable
    private T currentValue;
    @Nullable
    private UnaryOperator<T> setProcessor;
    @Nullable
    private UnaryOperator<T> getProcessor;
    // The list and the map are immutable and get replaced when something changes, so copies of the property can share them, and listeners can add and remove listeners
    private List<PropertyListener<? super T>> listeners = List.of();
    private Map<PropertyAttachment<?>, Object> attachments = Map.of();
    @Nullable
    private String labelKey;
    @Nullable
    private Predicate<String> inputValidator;
    private boolean disabled;

    /**
     * @param key the name of the property in files. Has to be unique in its {@link PropertyHolder} and follow the rules for names of {@link PropertyContainer}.
     * @param defaultValue is also the current value until something else gets set
     */
    public Property(@NotNull String key, @Nullable T defaultValue, @NotNull PropertyCodec<T> codec) {
        this.key = Objects.requireNonNull(key);
        this.codec = Objects.requireNonNull(codec);
        this.defaultValue = defaultValue;
        this.currentValue = defaultValue;
    }

    @NotNull
    public final String getKey() {
        return this.key;
    }

    @NotNull
    public final PropertyCodec<T> getCodec() {
        return this.codec;
    }

    // ---------------------------------------- Value ----------------------------------------

    /**
     * The current value. It is only NULL if it got set to NULL, or if there is no default value.
     */
    @Nullable
    public T get() {
        return this.processGet(this.currentValue);
    }

    /**
     * The current value, or the default value if the current one is NULL.
     *
     * @throws NullPointerException If both are NULL.
     */
    @NotNull
    public T getOrDefault() {
        return Objects.requireNonNull(this.getOrNullableDefault(), this.key);
    }

    /**
     * The current value, the default value if the current one is NULL, or the fallback if both are NULL.
     */
    @NotNull
    public T getOrElse(@NotNull T fallback) {
        T value = this.getOrNullableDefault();
        return (value != null) ? value : Objects.requireNonNull(fallback);
    }

    @Nullable
    protected final T getOrNullableDefault() {
        T value = this.get();
        return (value != null) ? value : this.processGet(this.defaultValue);
    }

    /**
     * Changes the value and then calls the listeners, also if the value is the same as before. This doesn't write anything into a file.
     *
     * <p>The {@link #setSetProcessor(UnaryOperator) set processor} can change the value first. Nothing else checks it, also not the {@link #setInputValidator(Predicate) input validator}.</p>
     *
     * @param value NULL means that there is no value. {@link #get()} returns NULL then, {@link #getOrDefault()} returns the default value, and nothing gets saved, so the property has its default
     *              value again after loading.
     */
    @NotNull
    public Property<T> set(@Nullable T value) {
        T processed = this.processSet(value);
        this.change(() -> this.storeValue(processed));
        return this;
    }

    /**
     * For code that only knows at runtime which type the property has.
     *
     * @param value has to be a value of the right type. A wrong type often only causes a {@link ClassCastException} later, when something reads the value.
     */
    @SuppressWarnings("unchecked")
    @NotNull
    public final Property<T> setUnchecked(@Nullable Object value) {
        return this.set((T) value);
    }

    @Nullable
    public final T getDefault() {
        return this.defaultValue;
    }

    /**
     * Doesn't change the current value. The {@link #setSetProcessor(UnaryOperator) set processor} doesn't see default values until the property gets reset to them.
     */
    @NotNull
    public Property<T> setDefault(@Nullable T value) {
        this.defaultValue = value;
        return this;
    }

    public boolean isDefault() {
        return Objects.equals(this.defaultValue, this.currentValue);
    }

    @NotNull
    public final Property<T> resetToDefault() {
        return this.set(this.defaultValue);
    }

    /**
     * Changes every value before it gets stored, for example to keep numbers in a range. Never gets NULL. Doesn't touch the current value, so set it before the first value gets set or loaded. It also
     * never sees the text of a {@link de.keksuccino.persephone.properties.types.ManualInputProperty#setManualInput(String) manual input}, so code that uses such a value has to limit it as well.
     */
    @NotNull
    public Property<T> setSetProcessor(@Nullable UnaryOperator<T> setProcessor) {
        this.setProcessor = setProcessor;
        return this;
    }

    /**
     * Changes what the property returns, without changing what it stores and saves. Runs every time something reads the value, so it should be fast. Never gets NULL.
     */
    @NotNull
    public Property<T> setGetProcessor(@Nullable UnaryOperator<T> getProcessor) {
        this.getProcessor = getProcessor;
        return this;
    }

    @Nullable
    protected T processSet(@Nullable T value) {
        return ((value != null) && (this.setProcessor != null)) ? this.setProcessor.apply(value) : value;
    }

    @Nullable
    protected T processGet(@Nullable T value) {
        return ((value != null) && (this.getProcessor != null)) ? this.getProcessor.apply(value) : value;
    }

    /**
     * The current value without the changes of the {@link #setGetProcessor(UnaryOperator) get processor}.
     */
    @Nullable
    protected final T getStoredValue() {
        return this.currentValue;
    }

    /**
     * Only call this inside of {@link #change(Runnable)}, otherwise listeners don't notice the new value.
     */
    protected final void storeValue(@Nullable T value) {
        this.currentValue = value;
    }

    // ---------------------------------------- Listeners ----------------------------------------

    /**
     * The listener gets called every time something sets the value, also when it gets loaded or reset. It doesn't get called when placeholders in the value return something new.
     */
    @NotNull
    public Property<T> addListener(@NotNull PropertyListener<? super T> listener) {
        List<PropertyListener<? super T>> changed = new ArrayList<>(this.listeners);
        changed.add(Objects.requireNonNull(listener));
        this.listeners = List.copyOf(changed);
        return this;
    }

    public void removeListener(@NotNull PropertyListener<? super T> listener) {
        List<PropertyListener<? super T>> changed = new ArrayList<>(this.listeners);
        if (changed.remove(listener)) this.listeners = List.copyOf(changed);
    }

    /**
     * Every change of what the property stores has to go through this method, because it calls the listeners.
     */
    protected final void change(@NotNull Runnable change) {
        // Reading the value can be slow because of placeholders, so it only happens if somebody wants to know it
        if (this.listeners.isEmpty()) {
            change.run();
            return;
        }
        T oldValue = this.get();
        change.run();
        T newValue = this.get();
        for (PropertyListener<? super T> listener : this.listeners) {
            listener.onSet(oldValue, newValue);
        }
    }

    // ---------------------------------------- Saving and Copying ----------------------------------------

    /**
     * Adds the current value to the container, or removes the property from it if the value is NULL. Errors only get logged.
     */
    @NotNull
    public Property<T> serialize(@NotNull PropertyContainer container) {
        try {
            container.putProperty(this.key, this.getSerializedValue());
        } catch (Exception ex) {
            LOGGER.error("[PERSEPHONE] Failed to save property: {}", this.key, ex);
        }
        return this;
    }

    /**
     * Sets the value to the one in the container, or to the default value if the container has no valid one. Errors only get logged, and the property keeps its value then.
     */
    @NotNull
    public Property<T> deserialize(@NotNull PropertyContainer container) {
        try {
            this.setSerializedValue(container.getValue(this.key));
        } catch (Exception ex) {
            LOGGER.error("[PERSEPHONE] Failed to load property: {}", this.key, ex);
        }
        return this;
    }

    /**
     * The current value as text, for saving it somewhere else than in a {@link PropertyContainer}. NULL means that nothing should get saved.
     */
    @Nullable
    public String getSerializedValue() {
        return (this.currentValue != null) ? this.codec.encode(this.currentValue) : null;
    }

    /**
     * Sets the value to the one from {@link #getSerializedValue()}, or to the default value if the text is NULL or not valid.
     */
    public void setSerializedValue(@Nullable String text) {
        T value = (text != null) ? this.codec.decode(text) : null;
        this.set((value != null) ? value : this.defaultValue);
    }

    @NotNull
    public PropertySnapshot<T> createSnapshot() {
        return new PropertySnapshot<>(this.currentValue, null);
    }

    /**
     * Restores exactly what was stored, so the {@link #setSetProcessor(UnaryOperator) set processor} doesn't run. Listeners do.
     */
    public void applySnapshot(@NotNull PropertySnapshot<T> snapshot) {
        this.change(() -> this.storeValue(snapshot.value()));
    }

    /**
     * Copies what the other property has stored, but none of its other settings, like its default value.
     */
    public final void copyValueFrom(@NotNull Property<T> source) {
        this.applySnapshot(source.createSnapshot());
    }

    /**
     * Creates an independent copy with the same value and the same settings, also for classes that extend this one. It has no listeners, because they belong to the owner of the original property.
     * The value itself doesn't get copied. Classes with own fields that can't get shared have to override this method and copy them.
     */
    @SuppressWarnings("unchecked")
    @NotNull
    public Property<T> copy() {
        try {
            Property<T> copy = (Property<T>) this.clone();
            copy.listeners = List.of();
            return copy;
        } catch (CloneNotSupportedException ex) {
            throw new AssertionError(ex);
        }
    }

    // ---------------------------------------- For User Interfaces ----------------------------------------

    /**
     * The translation key of the name players see, or NULL if nobody set one. The property itself never uses it.
     */
    @Nullable
    public final String getLabelKey() {
        return this.labelKey;
    }

    /**
     * Sets the name players see in user interfaces. The property itself never uses it.
     *
     * @param labelKey a translation key, not the finished text. NULL removes the name.
     */
    @NotNull
    public Property<T> setLabelKey(@Nullable String labelKey) {
        this.labelKey = labelKey;
        return this;
    }

    /**
     * If the property accepts text a player entered for it. Only user interfaces have to ask, the property itself never does.
     */
    public final boolean isValidInput(@NotNull String text) {
        return (this.inputValidator == null) || this.inputValidator.test(text);
    }

    /**
     * Tells user interfaces which text players can enter. They have to ask for it with {@link #isValidInput(String)}. <b>The property itself never uses it</b>, so {@link #set(Object)} and loading
     * still accept everything. Use {@link #setSetProcessor(UnaryOperator)} to limit the value itself.
     *
     * @param inputValidator returns if the text is fine. NULL allows every text.
     */
    @NotNull
    public Property<T> setInputValidator(@Nullable Predicate<String> inputValidator) {
        this.inputValidator = inputValidator;
        return this;
    }

    /**
     * If user interfaces shouldn't show the property. Code can still change it, and it still gets saved and loaded.
     */
    public final boolean isDisabled() {
        return this.disabled;
    }

    /**
     * Asks user interfaces not to show the property to players. Nothing else changes: code can still set it, and it still gets saved and loaded.
     */
    @NotNull
    public Property<T> setDisabled(boolean disabled) {
        this.disabled = disabled;
        return this;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public final <A> A getAttachment(@NotNull PropertyAttachment<A> attachment) {
        return (A) this.attachments.get(attachment);
    }

    /**
     * @param value NULL removes the attachment
     */
    @NotNull
    public <A> Property<T> setAttachment(@NotNull PropertyAttachment<A> attachment, @Nullable A value) {
        Map<PropertyAttachment<?>, Object> changed = new HashMap<>(this.attachments);
        if (value != null) {
            changed.put(attachment, value);
        } else {
            changed.remove(attachment);
        }
        this.attachments = Map.copyOf(changed);
        return this;
    }

    @Override
    public String toString() {
        return this.key + "=" + this.currentValue;
    }

}
