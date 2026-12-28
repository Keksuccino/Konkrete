package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Remembers values of any type while the game runs, for example what an object has to know about itself after it got rebuilt. Can't get saved, use {@link PropertyContainer} for that.
 */
public class RuntimePropertyContainer {

    private final Map<String, Object> properties = new HashMap<>();

    /**
     * @param value NULL removes the property
     */
    @NotNull
    public RuntimePropertyContainer putProperty(@NotNull String key, @Nullable Object value) {
        if (value != null) {
            this.properties.put(Objects.requireNonNull(key), value);
        } else {
            this.removeProperty(key);
        }
        return this;
    }

    @NotNull
    public RuntimePropertyContainer putPropertyIfAbsent(@NotNull String key, @NotNull Object value) {
        this.properties.putIfAbsent(Objects.requireNonNull(key), Objects.requireNonNull(value));
        return this;
    }

    /**
     * Returns the property, and adds it first if it's missing. Every call for the same key has to use the same type of value.
     */
    @SuppressWarnings("unchecked")
    @NotNull
    public <T> T putPropertyIfAbsentAndGet(@NotNull String key, @NotNull T value) {
        T existing = (T) this.properties.putIfAbsent(Objects.requireNonNull(key), Objects.requireNonNull(value));
        return (existing != null) ? existing : value;
    }

    /**
     * @param type has to be the wrapper class for primitive types, like {@code Integer.class}
     * @return NULL if there is no such property, or if it has another type
     */
    @Nullable
    public <T> T getProperty(@NotNull String key, @NotNull Class<T> type) {
        Object value = this.properties.get(key);
        return type.isInstance(value) ? type.cast(value) : null;
    }

    /**
     * @see #getProperty(String, Class)
     */
    @Nullable
    public Boolean getBooleanProperty(@NotNull String key) {
        return this.getProperty(key, Boolean.class);
    }

    /**
     * @see #getProperty(String, Class)
     */
    @Nullable
    public String getStringProperty(@NotNull String key) {
        return this.getProperty(key, String.class);
    }

    /**
     * @see #getProperty(String, Class)
     */
    @Nullable
    public Integer getIntegerProperty(@NotNull String key) {
        return this.getProperty(key, Integer.class);
    }

    public boolean hasProperty(@NotNull String key) {
        return this.properties.containsKey(key);
    }

    @NotNull
    public RuntimePropertyContainer removeProperty(@NotNull String key) {
        this.properties.remove(key);
        return this;
    }

    public void clear() {
        this.properties.clear();
    }

}
