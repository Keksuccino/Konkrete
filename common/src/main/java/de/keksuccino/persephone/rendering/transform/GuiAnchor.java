package de.keksuccino.persephone.rendering.transform;

import org.jetbrains.annotations.NotNull;

/**
 * One of nine points of a rectangle: its corners, the centers of its edges, and its center. Used to place things relative to the screen or to each other, so they stay at the right place when the window
 * or their own size changes.
 */
public enum GuiAnchor {

    TOP_LEFT(0.0F, 0.0F),
    TOP(0.5F, 0.0F),
    TOP_RIGHT(1.0F, 0.0F),
    LEFT(0.0F, 0.5F),
    CENTER(0.5F, 0.5F),
    RIGHT(1.0F, 0.5F),
    BOTTOM_LEFT(0.0F, 1.0F),
    BOTTOM(0.5F, 1.0F),
    BOTTOM_RIGHT(1.0F, 1.0F);

    private final float horizontal;
    private final float vertical;

    GuiAnchor(float horizontal, float vertical) {
        this.horizontal = horizontal;
        this.vertical = vertical;
    }

    /**
     * Finds the anchor that fits best for something at this place of the screen. Splits the screen into nine equal parts, and returns the one that the center of the area is in.
     */
    @NotNull
    public static GuiAnchor closestTo(@NotNull GuiArea area, float screenWidth, float screenHeight) {
        int column = Math.clamp((int)((area.x() + (area.width() * 0.5F)) * 3.0F / screenWidth), 0, 2);
        int row = Math.clamp((int)((area.y() + (area.height() * 0.5F)) * 3.0F / screenHeight), 0, 2);
        return values()[(row * 3) + column];
    }

    /**
     * @return 0 for the left side, 0.5 for the center, 1 for the right side.
     */
    public float horizontal() {
        return this.horizontal;
    }

    /**
     * @return 0 for the top, 0.5 for the center, 1 for the bottom.
     */
    public float vertical() {
        return this.vertical;
    }

}
