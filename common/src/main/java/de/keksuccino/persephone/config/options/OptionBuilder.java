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
     * Limits a number to a range, see {@link NumberRange}. In a config screen, the option gets an input field.
     */
    @NotNull
    public OptionBuilder<T> range(@NotNull T min, @NotNull T max) {
        return this.numberRange(min, max, null);
    }

    /**
     * Limits a number to a range, see {@link NumberRange}. In a config screen, the option gets a slider with these steps.
     *
     * @param step The range must divide evenly by it.
     */
    @NotNull
    public OptionBuilder<T> range(@NotNull T min, @NotNull T max, @NotNull T step) {
        return this.numberRange(min, max, Objects.requireNonNull(step));
    }

    /**
     * Only allows these values. Enums don't need this if all of their constants are allowed.
     */
    @SafeVarargs
    @NotNull
    public final OptionBuilder<T> allowedValues(@NotNull T... values) {
        return this.limits(new AllowedValues<>(List.of(values)));
    }

    /**
     * Replaces all limits that got set before.
     */
    @NotNull
    public OptionBuilder<T> limits(@NotNull OptionLimits<T> limits) {
        this.limits = Objects.requireNonNull(limits);
        return this;
    }

    /**
     * Takes over the value of a key the option had before, in the same section.
     *
     * @see #renamedFrom(String, String)
     */
    @NotNull
    public OptionBuilder<T> renamedFrom(@NotNull String oldKey) {
        return this.renamedFrom(this.path.getSection(), oldKey);
    }

    /**
     * Takes over the value of a place the option had before, as long as the file has no value at the current one. If it had multiple ones, add the newest first.
     * Old values that don't fit to the type or the limits stay where they are. To convert them, read them with {@link JsonConfig#optional} after declaring all options.
     *
     * @param oldSection {@code null} if the option had no section.
     */
    @NotNull
    public OptionBuilder<T> renamedFrom(@Nullable String oldSection, @NotNull String oldKey) {
        this.previousPaths.add(JsonConfig.ValuePath.of(oldSection, oldKey));
        return this;
    }

    /**
     * Creates the option and loads its value.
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
