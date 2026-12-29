package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * An object with settings. Can write all of them into a {@link PropertyContainer}, read them from one, copy them and reset them at once.
 *
 * <pre>{@code
 * public class Panel implements PropertyHolder {
 *
 *     // Has to be the first field, because the other ones use it
 *     private final Map<String, Property<?>> properties = new LinkedHashMap<>();
 *
 *     public final IntegerProperty width = this.putProperty(new IntegerProperty("width", 100));
 *     public final ColorProperty color = this.putProperty(new ColorProperty("color", "#FFFFFF"));
 *
 *     public Map<String, Property<?>> getPropertyMap() {
 *         return this.properties;
 *     }
 *
 * }
 *
 * // Nothing gets saved on its own, so every container has to get into a file
 * Panel panel = new Panel();
 * PropertyContainer container = new PropertyContainer("panel");
 * panel.serializeProperties(container);
 * PropertyContainerSet panels = new PropertyContainerSet("my_panels");
 * panels.putContainer(container);
 * PropertiesParser.write(file, panels);
 * }</pre>
 */
public interface PropertyHolder {

    /**
     * All properties by their {@link Property#getKey() key}. Has to return the same mutable map every time. Its order is the order the properties get saved in, so use a {@link LinkedHashMap}.
     */
    @NotNull
    Map<String, Property<?>> getPropertyMap();

    /**
     * Creates a holder that isn't part of another object.
     */
    @NotNull
    static PropertyHolder create() {
        Map<String, Property<?>> properties = new LinkedHashMap<>();
        return () -> properties;
    }

    /**
     * Always shows the current properties of the holder, so don't add or remove properties while going through it.
     */
    @NotNull
    default Collection<Property<?>> getProperties() {
        return this.getPropertyMap().values();
    }

    @Nullable
    default Property<?> getProperty(@NotNull String key) {
        return this.getPropertyMap().get(key);
    }

    /**
     * @return NULL if the holder doesn't have the property, or if it has another type
     */
    @Nullable
    default <P extends Property<?>> P getProperty(@NotNull String key, @NotNull Class<P> type) {
        Property<?> property = this.getProperty(key);
        return type.isInstance(property) ? type.cast(property) : null;
    }

    /**
     * Replaces the property that already has the same key, if there is one.
     */
    @NotNull
    default <P extends Property<?>> P putProperty(@NotNull P property) {
        this.getPropertyMap().put(property.getKey(), property);
        return property;
    }

    default void removeProperty(@NotNull String key) {
        this.getPropertyMap().remove(key);
    }

    /**
     * Writes the values of all properties into the container, also the ones that are default. This doesn't save the container, see {@link PropertiesParser#write} for that.
     *
     * @see Property#serialize(PropertyContainer)
     */
    default void serializeProperties(@NotNull PropertyContainer container) {
        this.getProperties().forEach(property -> property.serialize(container));
    }

    /**
     * Sets all properties to the values in the container. <b>Properties that the container doesn't have, or that have no valid value in it, go back to their default</b>, so this can't load only some
     * of them. Everything in the container that isn't a property of this holder gets ignored.
     *
     * @see Property#deserialize(PropertyContainer)
     */
    default void deserializeProperties(@NotNull PropertyContainer container) {
        this.getProperties().forEach(property -> property.deserialize(container));
    }

    default void resetProperties() {
        this.getProperties().forEach(Property::resetToDefault);
    }

    /**
     * Copies the values of all properties this holder has as well, with the same key and the same class.
     *
     * @param filter gets the properties of the source and decides which ones get copied, for example only the ones that are not {@link Property#isDefault() default}
     * @see Property#copyValueFrom(Property)
     */
    @SuppressWarnings("unchecked")
    default void copyPropertyValuesFrom(@NotNull PropertyHolder source, @NotNull Predicate<Property<?>> filter) {
        for (Property<?> property : source.getProperties()) {
            Property<?> target = this.getProperty(property.getKey());
            // Properties with the same key and class have the same type of value, because they are the same setting of two objects
            if ((target != null) && (target.getClass() == property.getClass()) && filter.test(property)) ((Property<Object>) target).copyValueFrom((Property<Object>) property);
        }
    }

}
