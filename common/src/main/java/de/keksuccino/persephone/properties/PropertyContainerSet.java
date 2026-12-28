package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The content of a whole property file, see {@link PropertiesParser}. The type tells what the file is for.
 */
public class PropertyContainerSet {

    @NotNull
    private String type;
    private final List<PropertyContainer> containers = new ArrayList<>();

    public PropertyContainerSet(@NotNull String type) {
        this.type = Objects.requireNonNull(type);
    }

    /**
     * Adds the container at the end. There can be multiple containers of the same type.
     */
    public void putContainer(@NotNull PropertyContainer container) {
        this.containers.add(Objects.requireNonNull(container));
    }

    /**
     * The list of this set, not a copy, so it can be used to remove or reorder containers.
     */
    @NotNull
    public List<PropertyContainer> getContainers() {
        return this.containers;
    }

    @NotNull
    public List<PropertyContainer> getContainersOfType(@NotNull String type) {
        List<PropertyContainer> matches = new ArrayList<>();
        for (PropertyContainer container : this.containers) {
            if (container.getType().equals(type)) matches.add(container);
        }
        return matches;
    }

    @Nullable
    public PropertyContainer getFirstContainerOfType(@NotNull String type) {
        for (PropertyContainer container : this.containers) {
            if (container.getType().equals(type)) return container;
        }
        return null;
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
        return this.type + this.containers;
    }

}
