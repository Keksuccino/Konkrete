package de.keksuccino.persephone.config.options;

import de.keksuccino.persephone.config.ConfigSection;
import org.jetbrains.annotations.NotNull;
import java.lang.reflect.Type;
import java.util.List;

/**
 * A group of related options in a {@link ModOptions} class. In the file, it's a named JSON object, and in a config screen, it can be a tab.
 */
public final class OptionSection extends ConfigSection {

    private final ModOptions options;

    OptionSection(@NotNull ModOptions options, @NotNull String name) {
        super(options, name);
        this.options = options;
    }

    /**
     * Declares an option without limits and infers its type from the default value.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue).create();
    }

    /**
     * Declares an option without limits and with an explicit type. Lists and other types with parameters need this, with a type from a Gson TypeToken.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.define(key, type, defaultValue).create();
    }

    /**
     * Starts to declare an option that has limits or got renamed.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue.getClass(), defaultValue);
    }

    /**
     * Starts to declare an option that has limits or got renamed, with an explicit type.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return new OptionBuilder<>(this.options, this.getName(), key, type, defaultValue);
    }

    /**
     * @return All options that got declared in this section so far, in the order of their declaration.
     */
    @NotNull
    public List<Option<?>> getOptions() {
        return this.options.getOptions().stream().filter(option -> this.getName().equals(option.getSection())).toList();
    }

}
