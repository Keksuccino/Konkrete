package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Named texts that belong together, like everything about one waypoint. This is one {@code type { ... }} block of a property file, see {@link PropertiesParser}.
 *
 * <p>Properties stay in the order they got added in. Values can be any text. Names and types should only have normal characters: spaces in them get lost in files,
 * and line breaks, brackets or {@code =} in them break the whole block.</p>
 */
public class PropertyContainer {

    @NotNull
    private String type;
    private final Map<String, String> properties = new LinkedHashMap<>();
    private boolean overwriteProtected;

    public PropertyContainer(@NotNull String type) {
        this.type = Objects.requireNonNull(type);
    }

    /**
     * Line breaks in the value become {@code \n}.
     *
     * @param value gets saved as its {@link Object#toString() text}. NULL removes the property.
     * @throws IllegalStateException If the container already has the property and is {@link #setOverwriteProtected(boolean) protected}.
     */
    public void putProperty(@NotNull String name, @Nullable Object value) {
        if (value instanceof Property<?>) throw new IllegalArgumentException("Use the serialize() method of the property to add it to a container: " + name);
        this.requireOverwritable(name);
        if (value != null) {
            this.properties.put(Objects.requireNonNull(name), PropertyValueFormat.normalize(value.toString()));
        } else {
            this.removeProperty(name);
        }
    }

    /**
     * Copies all properties of the other container, but not its type.
     *
     * @throws IllegalStateException If the containers share a property and this one is {@link #setOverwriteProtected(boolean) protected}. None of the properties got copied then.
     */
    public void putAll(@NotNull PropertyContainer container) {
        if (this.overwriteProtected) container.properties.keySet().forEach(this::requireOverwritable);
        this.properties.putAll(container.properties);
    }

    /**
     * For values that went through {@link PropertyValueFormat} already.
     */
    void putNormalizedProperty(@NotNull String name, @NotNull String value) {
        this.properties.put(name, value);
    }

    private void requireOverwritable(@NotNull String name) {
        if (this.overwriteProtected && this.properties.containsKey(name)) throw new IllegalStateException("The container already has a property with this name: " + name);
    }

    @Nullable
    public String getValue(@NotNull String name) {
        return this.properties.get(Objects.requireNonNull(name));
    }

    @NotNull
    public String getValue(@NotNull String name, @NotNull String fallback) {
        String value = this.getValue(name);
        return (value != null) ? value : Objects.requireNonNull(fallback);
    }

    public boolean hasProperty(@NotNull String name) {
        return this.properties.containsKey(Objects.requireNonNull(name));
    }

    public void removeProperty(@NotNull String name) {
        this.properties.remove(Objects.requireNonNull(name));
    }

    /**
     * All names and values. Always shows the current content of the container, so don't change the container while going through it.
     */
    @NotNull
    @UnmodifiableView
    public Map<String, String> getProperties() {
        return Collections.unmodifiableMap(this.properties);
    }

    public boolean isOverwriteProtected() {
        return this.overwriteProtected;
    }

    /**
     * A protected container throws an exception if something tries to replace one of its properties. Helps to find names that get used twice when different code adds properties to the same container.
     * Removing properties always works.
     */
    public void setOverwriteProtected(boolean overwriteProtected) {
        this.overwriteProtected = overwriteProtected;
    }

    @NotNull
    public String getType() {
        return this.type;
    }

    public void setType(@NotNull String type) {
        this.type = Objects.requireNonNull(type);
    }

    @Override
    public String toString() {
        return this.type + this.properties;
    }

}
