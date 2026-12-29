package de.keksuccino.persephone.config;

import org.jetbrains.annotations.NotNull;
import java.lang.reflect.Type;
import java.util.Objects;

/**
 * A group of values in a {@link JsonConfig}. Get one from {@link JsonConfig#section(String)}. In the file, it's a JSON object with the name of the section, so the same key can exist in multiple
 * sections.
 */
public class ConfigSection {

    private final JsonConfig config;
    private final String name;

    protected ConfigSection(@NotNull JsonConfig config, @NotNull String name) {
        this.config = Objects.requireNonNull(config);
        this.name = Objects.requireNonNull(name);
    }

    /**
     * Defines a value with a default in this section. Good for numbers, booleans, texts, enums and own classes. Call this only once for every key and keep the returned object.
     *
     * <p><b>Lists, maps and other types with parameters don't work here</b>, because the default value alone doesn't tell the type of their entries. Use {@link #option(String, Type, Object)} for
     * them, and also for values that can be of another class than the default, like an {@code InetAddress}.</p>
     *
     * @param defaultValue The value until something else gets set, and also if the file has a value of the wrong type. It only gets written into the file by {@link JsonConfig#save()} or when any
     *                     value changes.
     * @throws IllegalArgumentException If the key is blank or already defined in this section, if the default is a list, a map or something else with type parameters, or if it can't get stored as
     *         JSON and read again.
     */
    @NotNull
    public <T> ConfigValue<T> option(@NotNull String key, @NotNull T defaultValue) {
        return this.config.option(this.name, key, defaultValue);
    }

    /**
     * Defines a value with a default and a certain type in this section. Lists, maps and other types with parameters need this, with a type from a Gson {@link com.google.gson.reflect.TypeToken}:
     *
     * <pre>{@code
     * Type type = new TypeToken<List<String>>() {}.getType();
     * ConfigValue<List<String>> names = section.option("names", type, List.of());
     * }</pre>
     *
     * <p>Call this only once for every key and keep the returned object.</p>
     *
     * @param type See {@link JsonConfig#option(String, Type, Object)}.
     * @param defaultValue The value until something else gets set, and also if the file has a value of the wrong type. It only gets written into the file by {@link JsonConfig#save()} or when any
     *                     value changes.
     * @throws IllegalArgumentException If the key is blank or already defined in this section, or if the default can't get stored as JSON and read again.
     */
    @NotNull
    public <T> ConfigValue<T> option(@NotNull String key, @NotNull Type type, @NotNull T defaultValue) {
        return this.config.option(this.name, key, type, defaultValue);
    }

    /**
     * Defines a value without a default in this section. Good for things that can be missing, like the last joined server.
     *
     * <p>While nobody set it, {@link ConfigValue#getValueOrNull()} returns {@code null}, {@link ConfigValue#getValueOrDefault(Object)} returns the given fallback, and {@link ConfigValue#getValue()}
     * throws an exception. Setting it to {@code null} removes it again. Call this only once for every key and keep the returned object.</p>
     *
     * @throws IllegalArgumentException If the key is blank or already defined in this section.
     */
    @NotNull
    public <T> ConfigValue<T> optional(@NotNull String key, @NotNull Class<T> type) {
        return this.config.optional(this.name, key, type);
    }

    /**
     * Defines a list, a map or another type with parameters as value without a default in this section. Everything else is the same as for {@link #optional(String, Class)}.
     *
     * @param type Comes from a Gson {@link com.google.gson.reflect.TypeToken}, see {@link #option(String, Type, Object)} for an example.
     * @throws IllegalArgumentException If the key is blank or already defined in this section.
     */
    @NotNull
    public <T> ConfigValue<T> optional(@NotNull String key, @NotNull Type type) {
        return this.config.optional(this.name, key, type);
    }

    @NotNull
    public JsonConfig getConfig() {
        return this.config;
    }

    @NotNull
    public String getName() {
        return this.name;
    }

}
