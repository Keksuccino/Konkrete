package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Movement of the mouse since the last frame while a button is held. If multiple buttons are held, it's the one that got pressed last.
 */
public final class MouseDragInputEvent extends MouseInputEvent {

    private final MouseButtonEvent event;
    private final double deltaX;
    private final double deltaY;

    MouseDragInputEvent(@Nullable Screen screen, double x, double y, @NotNull MouseButtonInfo button, double deltaX, double deltaY) {
        super(screen, x, y);
        this.event = new MouseButtonEvent(x, y, button);
        this.deltaX = deltaX;
        this.deltaY = deltaY;
    }

    /**
     * @return The input as vanilla event, for example to pass it on to a widget.
     */
    @NotNull
    public MouseButtonEvent getEvent() {
        return this.event;
    }

    /**
     * @return One of the {@code MOUSE_BUTTON_} constants in {@link com.mojang.blaze3d.platform.InputConstants}.
     */
    public int getButton() {
        return this.event.button();
    }

    /**
     * @return The horizontal distance since the last frame in GUI units, not since the button got pressed. Positive values go to the right.
     */
    public double getDeltaX() {
        return this.deltaX;
    }

    /**
     * @return The vertical distance since the last frame in GUI units, not since the button got pressed. Positive values go down.
     */
    public double getDeltaY() {
        return this.deltaY;
    }

}
