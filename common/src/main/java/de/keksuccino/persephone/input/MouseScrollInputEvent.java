package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * A turn of the mouse wheel or a scroll gesture. The distances already include the scroll settings of the user, like the ones screens get.
 */
public final class MouseScrollInputEvent extends MouseInputEvent {

    private final double deltaX;
    private final double deltaY;

    MouseScrollInputEvent(@Nullable Screen screen, double x, double y, double deltaX, double deltaY) {
        super(screen, x, y);
        this.deltaX = deltaX;
        this.deltaY = deltaY;
    }

    /**
     * @return Horizontal distance, which is 0 for most mouse wheels.
     */
    public double getDeltaX() {
        return this.deltaX;
    }

    /**
     * @return Vertical distance. Positive values scroll up. Trackpads send many small values below 1.
     */
    public double getDeltaY() {
        return this.deltaY;
    }

}
