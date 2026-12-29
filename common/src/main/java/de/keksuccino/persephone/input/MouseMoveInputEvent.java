package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * All movement of the mouse since the last frame. In worlds, the cursor stays where it is, so only the distances matter there. They are the plain movement of the mouse, without the sensitivity that
 * the player set in the options.
 */
public final class MouseMoveInputEvent extends MouseInputEvent {

    private final double deltaX;
    private final double deltaY;

    MouseMoveInputEvent(@Nullable Screen screen, double x, double y, double deltaX, double deltaY) {
        super(screen, x, y);
        this.deltaX = deltaX;
        this.deltaY = deltaY;
    }

    /**
     * @return The horizontal distance since the last frame in GUI units. Positive values go to the right.
     */
    public double getDeltaX() {
        return this.deltaX;
    }

    /**
     * @return The vertical distance since the last frame in GUI units. Positive values go down.
     */
    public double getDeltaY() {
        return this.deltaY;
    }

}
