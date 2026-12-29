package de.keksuccino.persephone.placeholder.placeholders.gui;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.jetbrains.annotations.NotNull;
import java.util.function.ToDoubleBiFunction;

/**
 * The position of the mouse in GUI units, the same one that screens get.
 */
public final class MousePositionPlaceholder extends BuiltInPlaceholder {

    private final ToDoubleBiFunction<MouseHandler, Window> position;

    private MousePositionPlaceholder(@NotNull String id, @NotNull String legacyIdentifier, @NotNull ToDoubleBiFunction<MouseHandler, Window> position) {
        super(id, Category.INPUT, PlaceholderAvailability.EVERYWHERE);
        this.withLegacyIdentifiers(legacyIdentifier);
        this.position = position;
    }

    @NotNull
    public static MousePositionPlaceholder x() {
        return new MousePositionPlaceholder("mouse_pos_x", "mouseposx", MouseHandler::getScaledXPos);
    }

    @NotNull
    public static MousePositionPlaceholder y() {
        return new MousePositionPlaceholder("mouse_pos_y", "mouseposy", MouseHandler::getScaledYPos);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        Minecraft minecraft = Minecraft.getInstance();
        return Integer.toString((int) this.position.applyAsDouble(minecraft.mouseHandler, minecraft.getWindow()));
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
