package de.keksuccino.persephone.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * One value of a {@link JsonConfig}. Get one from {@link JsonConfig#option(String, Object)}, or from {@link JsonConfig#optional(String, Class)} if it has no default. Changes get saved right away.
 * Reading the value is fast enough for every frame, and everything works in every thread.
 *
 * <p><b>Never modify the object that {@link #getValue()} returns</b>, for example a list. That saves nothing, and it can change the default value too, because both can be the same object. Set a
 * changed copy instead:</p>
 *
 * <pre>{@code
 * names.update(list -> {
 *     List<String> changed = new ArrayList<>(list);
 *     changed.add("Steve");
 *     return changed;
 * });
 * }</pre>
 *
 * <p>Override {@link JsonConfig#createValue(JsonConfig.ValuePath, Type, Object, boolean)} to use an own subclass, for example to limit values or to react to changes.
 * {@link de.keksuccino.persephone.config.options.Option} already does both.</p>
 */
public class ConfigValue<T> {

    private final JsonConfig config;
    private final JsonConfig.ValuePath path;
    private final Type type;
    @Nullable
    private final T defaultValue;
    private final boolean hasDefaultValue;
    @Nullable
    private volatile T storedValue;

    protected ConfigValue(@NotNull JsonConfig config, @NotNull JsonConfig.ValuePath path, @NotNull Type type, @Nullable T defaultValue, boolean hasDefaultValue) {
        this.config = Objects.requireNonNull(config);
        this.path = Objects.requireNonNull(path);
        this.type = Objects.requireNonNull(type);
        this.defaultValue = defaultValue;
        this.hasDefaultValue = hasDefaultValue;
    }

    /**
     * Gets the current value, or the default if there is none. Never modify the returned object, for example a list, because that saves nothing and can change the default too. Use {@link #update}
     * instead.
     *
     * @throws IllegalStateException If the value is {@link JsonConfig#optional(String, Class) optional} and nobody set it. Use {@link #getValueOrNull()} for these.
     */
    @NotNull
    public T getValue() {
        T value = this.storedValue;
        if (value != null) return value;
        if (this.hasDefaultValue) return Objects.requireNonNull(this.defaultValue);
        throw new IllegalStateException("Optional config value '" + this.getQualifiedKey() + "' is absent and has no default value.");
    }

    /**
     * Gets the current value, or {@code null} if it's {@link JsonConfig#optional(String, Class) optional} and nobody set it. Values with a default never return {@code null}, so {@link #getValue()} is
     * enough for them. Never modify the returned object.
     */
    @Nullable
    public T getValueOrNull() {
        T value = this.storedValue;
        return value != null ? value : this.defaultValue;
    }

    /**
     * Gets the current value, or the fallback if the value is {@link JsonConfig#optional(String, Class) optional} and nobody set it. The fallback doesn't get stored.
     *
     * <p>Values that got defined with a default never use the fallback. They return their own default instead.</p>
     */
    @NotNull
    public T getValueOrDefault(@NotNull T fallback) {
        T value = this.getValueOrNull();
        return value != null ? value : Objects.requireNonNull(fallback);
    }

    /**
     * Changes the value and saves it right away, in the thread that calls this. The result isn't always the given value:
     *
     * <ul>
     *     <li>If the file can't get written, that only gets logged, and the value goes back to the old one. An {@link de.keksuccino.persephone.config.options.Option} keeps the new one until the game
     *     closes.</li>
     *     <li>If the value has limits, a value that isn't allowed gets changed to an allowed one or ignored, see {@link #limitValue(Object)}.</li>
     * </ul>
     *
     * @param value {@code null} sets the default value, or removes the value if it's {@link JsonConfig#optional(String, Class) optional}.
     * @throws IllegalArgumentException If the value can't get stored as JSON, for example {@code NaN} and infinite numbers.
     */
    @NotNull
    public ConfigValue<T> setValue(@Nullable T value) {
        if (value == null) {
            if (this.hasDefaultValue) {
                this.config.setValue(this, Objects.requireNonNull(this.defaultValue));
            } else {
                this.config.removeValue(this);
            }
        } else {
            this.config.setValue(this, value);
        }
        return this;
    }

    /**
     * Changes the value depending on the current one and saves it, for example {@code launches.update(count -> count + 1)}. Unlike with {@link #getValue()} and {@link #setValue(Object)}, no change of
     * another thread can get lost in between.
     *
     * @param updater Gets the current value and returns the new one, but never {@code null}. For lists and similar objects, it has to return a changed copy and leave the given one as it is. The
     *                config is locked while it runs, so waiting for other threads in here can freeze the game.
     * @throws IllegalStateException If the value is {@link JsonConfig#optional(String, Class) optional} and nobody set it.
     */
    @NotNull
    public ConfigValue<T> update(@NotNull UnaryOperator<T> updater) {
        this.config.updateValue(this, Objects.requireNonNull(updater));
        return this;
    }

    /**
     * Changes the value back to its default and saves that.
     *
     * @throws IllegalStateException If the value is {@link JsonConfig#optional(String, Class) optional}, because it has no default.
     */
    @NotNull
    public ConfigValue<T> resetToDefault() {
        if (!this.hasDefaultValue) throw new IllegalStateException("Optional config value '" + this.getQualifiedKey() + "' has no default value.");
        return this.setValue(this.defaultValue);
    }

    /**
     * Deletes the value from the file. This is for {@link JsonConfig#optional(String, Class) optional} values, which are not set anymore after it.
     *
     * <p>Use {@link #resetToDefault()} for values with a default. They return their default after this, but it gets written into the file again at the next start or {@link JsonConfig#reload()}.</p>
     */
    @NotNull
    public ConfigValue<T> remove() {
        this.config.removeValue(this);
        return this;
    }

    /**
     * If an {@link JsonConfig#optional(String, Class) optional} value is set. This doesn't tell if somebody changed a value with a default, because it's also {@code true} if the default is stored.
     */
    public boolean isPresent() {
        return this.storedValue != null;
    }

    public boolean hasDefaultValue() {
        return this.hasDefaultValue;
    }

    /**
     * @throws IllegalStateException If the value is {@link JsonConfig#optional(String, Class) optional}, see {@link #hasDefaultValue()}.
     */
    @NotNull
    public T getDefaultValue() {
        if (!this.hasDefaultValue) throw new IllegalStateException("Optional config value '" + this.getQualifiedKey() + "' has no default value.");
        return Objects.requireNonNull(this.defaultValue);
    }

    @NotNull
    public String getKey() {
        return this.path.getKey();
    }

    /**
     * @return The name of the section, or {@code null} for values outside of all sections.
     */
    @Nullable
    public String getSection() {
        return this.path.getSection();
    }

    /**
     * The section and the key together, like {@code hud.opacity}, or only the key for values outside of all sections. Good for log messages.
     */
    @NotNull
    public String getQualifiedKey() {
        return this.path.toString();
    }

    @NotNull
    public JsonConfig getConfig() {
        return this.config;
    }

    @NotNull
    public Type getType() {
        return this.type;
    }

    @NotNull
    public JsonConfig.ValuePath getPath() {
        return this.path;
    }

    /**
     * Gets called for every value that gets set or loaded. Override this to limit what the value can be.
     *
     * @return The value itself, another one to use instead, or {@code null} to reject it. A rejected change gets ignored, and a rejected value in the file gets replaced with the default.
     */
    @Nullable
    protected T limitValue(@NotNull T value) {
        return value;
    }

    /**
     * The places this value had in older versions of the config, newest first. If the file has no usable value at the current place, it gets moved from the first of them that has one.
     */
    @NotNull
    protected List<JsonConfig.ValuePath> getPreviousPaths() {
        return List.of();
    }

    /**
     * Gets called after {@link #getValueOrNull()} started to return something else, also because of {@link JsonConfig#reload()}, but not when the value gets defined.
     * The config is locked while this runs, so waiting for other threads in here can freeze the game.
     */
    protected void onValueChanged(@Nullable T previousValue, @Nullable T newValue) {
    }

    /**
     * Gets the stored value without falling back to the declared default.
     */
    @Nullable
    protected T getStoredValue() {
        return this.storedValue;
    }

    // Stays internal because it only changes the cached value. The config has to change its document in the same step, or the change never gets saved.
    void setStoredValue(@Nullable T storedValue) {
        this.storedValue = storedValue;
    }

}
