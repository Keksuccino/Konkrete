package de.keksuccino.persephone.input;

import de.keksuccino.persephone.math.GeometryUtils;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * An input that happened at a position. All positions and distances are in GUI units, like the ones of widgets, see {@link MouseInput#getX()}.
 */
public abstract sealed class MouseInputEvent extends InputEvent permits MouseButtonInputEvent, MouseMoveInputEvent, MouseDragInputEvent, MouseScrollInputEvent, FileDropInputEvent {

    private final double x;
    private final double y;

    MouseInputEvent(@Nullable Screen screen, double x, double y) {
        super(screen);
        this.x = x;
        this.y = y;
    }

    public double getX() {
        return this.x;
    }

    public double getY() {
        return this.y;
    }

    /**
     * Checks if the input happened inside of the area.
     */
    public boolean isInArea(double x, double y, double width, double height) {
        return GeometryUtils.isInRect(this.x, this.y, x, y, width, height);
    }

}
