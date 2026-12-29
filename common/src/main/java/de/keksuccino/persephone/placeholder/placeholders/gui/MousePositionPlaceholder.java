package de.keksuccino.persephone.placeholder.placeholders.gui;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleBiFunction;

/**
 * The position of the mouse in GUI units, the same one that screens get.
 */
public final class MousePositionPlaceholder extends BuiltInPlaceholder {

    private static final String FROZEN_POSITION = "10";
    private static final List<BooleanSupplier> FREEZE_CONDITIONS = new CopyOnWriteArrayList<>();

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

    /**
     * Makes the mouse stay at the position 10, 10 for placeholders as long as the condition is TRUE. Good for editors, because nobody can grab something that always follows the mouse.
     *
     * @param condition Gets asked every time and in every thread, so it has to be fast.
     */
    public static void freezeWhile(@NotNull BooleanSupplier condition) {
        FREEZE_CONDITIONS.add(Objects.requireNonNull(condition));
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        for (BooleanSupplier condition : FREEZE_CONDITIONS) {
            if (condition.getAsBoolean()) return FROZEN_POSITION;
        }
        Minecraft minecraft = Minecraft.getInstance();
        return Integer.toString((int) this.position.applyAsDouble(minecraft.mouseHandler, minecraft.getWindow()));
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
