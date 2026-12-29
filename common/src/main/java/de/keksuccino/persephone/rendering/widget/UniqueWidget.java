package de.keksuccino.persephone.rendering.widget;

import net.minecraft.client.gui.components.AbstractWidget;
import org.jetbrains.annotations.Nullable;

/**
 * Gives widgets an identifier, so other code can find them again, no matter where they are and what their label says. Gets added to {@link AbstractWidget} by a mixin, so all widgets have it, also the
 * ones of Minecraft and other mods:
 *
 * <pre>{@code
 * ((UniqueWidget) button).setWidgetIdentifier_Persephone("mymod.open_settings");
 * }</pre>
 *
 * Nothing checks if an identifier already exists, so make sure that no other widget of the same screen has it. Screens create new widgets when they get opened or resized, and these need their
 * identifier again.
 */
public interface UniqueWidget {

    /**
     * Sets the identifier of this widget.
     *
     * @param identifier The new identifier, or NULL to remove the current one.
     * @return This widget.
     */
    AbstractWidget setWidgetIdentifier_Persephone(@Nullable String identifier);

    /**
     * Gets the identifier of this widget.
     *
     * @return The identifier, or NULL if nothing gave this widget one.
     */
    @Nullable
    String getWidgetIdentifier_Persephone();

}
