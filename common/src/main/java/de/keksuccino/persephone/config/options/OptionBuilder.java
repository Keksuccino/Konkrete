package de.keksuccino.persephone.config.options;

import de.keksuccino.persephone.config.JsonConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Declares an option that needs more than a key and a default value. Get one from {@link OptionSection#define} or {@link ModOptions#define}. The option doesn't exist before {@link #create()} gets called.
 */
public final class OptionBuilder<T> {

    final JsonConfig.ValuePath path;
    final Type type;
    final T defaultValue;
    final List<JsonConfig.ValuePath> previousPaths = new ArrayList<>();
    @Nullable
    OptionLimits<T> limits;

    private final ModOptions options;

    OptionBuilder(@NotNull ModOptions options, @Nullable String section, @NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        this.options = options;
        this.path = JsonConfig.ValuePath.of(section, key);
        this.type = Objects.requireNonNull(type);
        this.defaultValue = Objects.requireNonNull(defaultValue);
    }

    /**
     * Limits a number to a range. Numbers outside of it become the minimum or maximum. In a config screen, the option gets an input field.
     *
     * @throws IllegalArgumentException If the option isn't an Integer, Long, Float or Double, or if the minimum isn't smaller than the maximum.
     */
    @NotNull
    public OptionBuilder<T> range(@NotNull T min, @NotNull T max) {
        return this.numberRange(min, max, null);
    }

    /**
     * Limits a number to a range, and turns it into a slider in config screens. Numbers outside of the range become the minimum or maximum.
     *
     * @param step The distance between two positions of the slider. The range must divide evenly by it. It doesn't limit the value itself, so code and the file can still use numbers between the
     *             steps.
     * @throws IllegalArgumentException If the option isn't an Integer, Long, Float or Double, if the minimum isn't smaller than the maximum, or if the range doesn't divide evenly by the step.
     */
    @NotNull
    public OptionBuilder<T> range(@NotNull T min, @NotNull T max, @NotNull T step) {
        return this.numberRange(min, max, Objects.requireNonNull(step));
    }

    /**
     * Only allows these values. All others get ignored when something sets them, and replaced with the default when they are in the file. In a config screen, the player switches through the values in
     * this order. Enums don't need this if all of their constants are allowed.
     */
    @SafeVarargs
    @NotNull
    public final OptionBuilder<T> allowedValues(@NotNull T... values) {
        return this.limits(new AllowedValues<>(List.of(values)));
    }

    /**
     * Sets own rules for the value, for everything that {@link #range} and {@link #allowedValues} don't cover, for example {@code limits(text -> text.isBlank() ? null : text.trim())}.
     *
     * <p>An option can only have one kind of limits, so calling this, {@code range} or {@code allowedValues} replaces the limits from before.</p>
     *
     * @param limits Gets every value that gets set or loaded, and returns the value to use, or {@code null} to reject it, see {@link OptionLimits#limit(Object)}.
     */
    @NotNull
    public OptionBuilder<T> limits(@NotNull OptionLimits<T> limits) {
        this.limits = Objects.requireNonNull(limits);
        return this;
    }

    /**
     * For options that had another key in older versions of the mod, but in the same section. Players keep the value they had.
     *
     * @see #renamedFrom(String, String)
     */
    @NotNull
    public OptionBuilder<T> renamedFrom(@NotNull String oldKey) {
        return this.renamedFrom(this.path.getSection(), oldKey);
    }

    /**
     * For options that had another key or were in another section in older versions of the mod. If the file has no usable value for the option yet, the value gets moved from the old place to the new
     * one, so players keep it. If the option got renamed multiple times, call this once for every old name, starting with the newest one.
     *
     * <p>The limits of the option also apply to old values, so a number outside of the range becomes the minimum or maximum. Values that have the wrong type or get rejected by the limits stay at the
     * old place. To convert them, read them with {@link JsonConfig#optional} after declaring all options. Doing that earlier would turn this method off, because it skips names that something else
     * uses.</p>
     *
     * @param oldSection {@code null} if the option had no section.
     */
    @NotNull
    public OptionBuilder<T> renamedFrom(@Nullable String oldSection, @NotNull String oldKey) {
        this.previousPaths.add(JsonConfig.ValuePath.of(oldSection, oldKey));
        return this;
    }

    /**
     * Creates the option, loads its value, and adds it to the file if it's missing there.
     *
     * @throws IllegalArgumentException If the limits don't allow the default value, if the section already has an option with this key, or if the default can't get stored as JSON and
     *         read again.
     */
    @NotNull
    public Option<T> create() {
        return this.options.addOption(new Option<>(this.options, this));
    }

    // Safe, because all numbers of the range have the type of the option
    @SuppressWarnings("unchecked")
    @NotNull
    private OptionBuilder<T> numberRange(@NotNull T min, @NotNull T max, @Nullable T step) {
        if (!(min instanceof Number minNumber) || !(max instanceof Number maxNumber)) throw new IllegalArgumentException("Option '" + this.path + "' can't have a range, because it's no number.");
        return this.limits((OptionLimits<T>) new NumberRange<>(minNumber, maxNumber, (Number) step));
    }

}
