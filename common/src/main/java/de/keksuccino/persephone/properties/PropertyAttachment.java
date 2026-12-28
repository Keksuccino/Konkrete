package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * A key for extra data that code can add to every property, for example what a user interface needs to know about it, without having to extend the property classes.
 *
 * <pre>{@code
 * public static final PropertyAttachment<Tooltip> TOOLTIP = PropertyAttachment.create("tooltip");
 *
 * property.setAttachment(TOOLTIP, tooltip);
 * Tooltip tooltip = property.getAttachment(TOOLTIP);
 * }</pre>
 *
 * <p>Every key is its own, so mods that use the same name don't get in each other's way. Keep the key in a constant.</p>
 */
public final class PropertyAttachment<A> {

    private final String name;

    private PropertyAttachment(@NotNull String name) {
        this.name = Objects.requireNonNull(name);
    }

    /**
     * @param name only helps with debugging
     */
    @NotNull
    public static <A> PropertyAttachment<A> create(@NotNull String name) {
        return new PropertyAttachment<>(name);
    }

    @Override
    public String toString() {
        return this.name;
    }

}
