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
     * Declares an option without limits in this section. Good for booleans, numbers, texts, enums and own classes. To add limits, use {@link #define(String, Object)}.
     *
     * <p><b>Don't use this for lists, maps and other types with parameters.</b> It only knows the class of the default value, so after a restart, the saved value of the player can't get read anymore,
     * or its entries have the wrong type. Use {@link #option(String, Type, Object)} for them.</p>
     *
     * @throws IllegalArgumentException If the key is blank or already declared in this section, or if the default can't get stored as JSON.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue).create();
    }

    /**
     * Declares an option without limits, but with a certain type in this section. Lists, maps and other types with parameters need this. To add limits, use {@link #define(String, Type, Object)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, like {@code new TypeToken<List<String>>() {}.getType()}.
     * @throws IllegalArgumentException If the key is blank or already declared in this section, or if the default can't get stored as JSON.
     */
    @NotNull
    @Override
    public <T> Option<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.define(key, type, defaultValue).create();
    }

    /**
     * For options in this section that need limits or had another name in older versions of the mod. All other ones are easier with {@link #option(String, Object)}.
     *
     * <p><b>Don't use this for lists, maps and other types with parameters.</b> It only knows the class of the default value, so after a restart, the saved value of the player can't get read anymore,
     * or its entries have the wrong type. Use {@link #define(String, Type, Object)} for them.</p>
     *
     * @return A builder. The option doesn't exist before {@link OptionBuilder#create()} gets called on it.
     */
    @NotNull
    public <T> OptionBuilder<T> define(@NotNull String key, @NotNull T defaultValue) {
        return this.define(key, defaultValue.getClass(), defaultValue);
    }

    /**
     * For lists, maps and other types with parameters in this section that need limits or had another name in older versions of the mod. All other ones are easier with
     * {@link #option(String, Type, Object)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, like {@code new TypeToken<List<String>>() {}.getType()}.
     * @return A builder. The option doesn't exist before {@link OptionBuilder#create()} gets called on it.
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
