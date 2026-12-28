package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mouse button that got pressed or released.
 */
public final class MouseButtonInputEvent extends MouseInputEvent {

    private final MouseButtonEvent event;

    MouseButtonInputEvent(@Nullable Screen screen, double x, double y, @NotNull MouseButtonInfo button) {
        super(screen, x, y);
        this.event = new MouseButtonEvent(x, y, button);
    }

    /**
     * @return The input as vanilla event, for example to pass it on to a widget.
     */
    @NotNull
    public MouseButtonEvent getEvent() {
        return this.event;
    }

    /**
     * @return One of the {@code MOUSE_BUTTON_} constants in {@link com.mojang.blaze3d.platform.InputConstants}. The left button is 1, the middle one is 2 and the right one is 3.
     */
    public int getButton() {
        return this.event.button();
    }

    /**
     * @return The held modifiers as bit mask, see the {@code MOD_} constants in {@link com.mojang.blaze3d.platform.InputConstants}.
     */
    public int getModifiers() {
        return this.event.modifiers();
    }

}
