package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * All movement of the mouse since the last frame. In worlds, the cursor stays where it is, so only the distances matter there.
 */
public final class MouseMoveInputEvent extends MouseInputEvent {

    private final double deltaX;
    private final double deltaY;

    MouseMoveInputEvent(@Nullable Screen screen, double x, double y, double deltaX, double deltaY) {
        super(screen, x, y);
        this.deltaX = deltaX;
        this.deltaY = deltaY;
    }

    public double getDeltaX() {
        return this.deltaX;
    }

    public double getDeltaY() {
        return this.deltaY;
    }

}
