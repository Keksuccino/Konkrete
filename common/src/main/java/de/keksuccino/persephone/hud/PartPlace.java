package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import org.jetbrains.annotations.NotNull;

/**
 * Where a part was, and how big the screen was at this time.
 */
record PartPlace(float x, float y, float width, float height, int screenWidth, int screenHeight) {

    @NotNull
    static PartPlace of(@NotNull GuiArea area, int screenWidth, int screenHeight) {
        return new PartPlace(area.x(), area.y(), area.width(), area.height(), screenWidth, screenHeight);
    }

    /**
     * Returns where the part most likely is on a screen with another size. Something at the right edge for example stays at the right edge.
     */
    @NotNull
    GuiArea moveToScreen(int newScreenWidth, int newScreenHeight) {
        GuiArea area = new GuiArea(this.x, this.y, this.width, this.height);
        if (DrawnArea.isFullscreen(area, this.screenWidth, this.screenHeight)) return new GuiArea(0.0F, 0.0F, newScreenWidth, newScreenHeight);
        GuiAnchor anchor = GuiAnchor.closestTo(area, this.screenWidth, this.screenHeight);
        float newX = this.x + ((newScreenWidth - this.screenWidth) * anchor.horizontal());
        float newY = this.y + ((newScreenHeight - this.screenHeight) * anchor.vertical());
        return new GuiArea(newX, newY, this.width, this.height);
    }

    /**
     * False if somebody broke the file that this comes from.
     */
    boolean isValid() {
        return (this.width > 0.0F) && (this.height > 0.0F) && (this.screenWidth > 0) && (this.screenHeight > 0) && Float.isFinite(this.x + this.y + this.width + this.height);
    }

}
