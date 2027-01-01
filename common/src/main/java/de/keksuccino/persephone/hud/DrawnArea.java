package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;

/**
 * Where the content of a part was in one frame, and how big the screen was at this time.
 */
final class DrawnArea {

    /** Something that is at least this big covers the whole screen. Not 1, because some overlays leave out a few pixels. */
    private static final float FULLSCREEN_SIZE = 0.98F;

    private float left;
    private float top;
    private float right;
    private float bottom;
    private int screenWidth;
    private int screenHeight;
    /** True if there is a single thing that covers the whole screen. */
    private boolean fullscreen;
    /** True if this is only the best guess so far, and the first better one replaces it. */
    private boolean vague;

    void startVague(@NotNull ScreenRectangle area, int screenWidth, int screenHeight) {
        this.start(area.left(), area.top(), area.right(), area.bottom(), screenWidth, screenHeight);
        this.vague = true;
        this.fullscreen = false;
    }

    void start(float left, float top, float right, float bottom, int screenWidth, int screenHeight) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.fullscreen = this.coversScreen(left, top, right, bottom);
        this.vague = false;
    }

    void add(@NotNull ScreenRectangle area) {
        if (this.vague) {
            this.start(area.left(), area.top(), area.right(), area.bottom(), this.screenWidth, this.screenHeight);
            return;
        }
        this.left = Math.min(this.left, area.left());
        this.top = Math.min(this.top, area.top());
        this.right = Math.max(this.right, area.right());
        this.bottom = Math.max(this.bottom, area.bottom());
        if (!this.fullscreen) this.fullscreen = this.coversScreen(area.left(), area.top(), area.right(), area.bottom());
    }

    @NotNull
    GuiArea toGuiArea() {
        return new GuiArea(this.left, this.top, this.right - this.left, this.bottom - this.top);
    }

    /**
     * Same as {@link #toGuiArea()}, but without what is outside of the screen. Maps for example are often bigger than what the player sees of them, and would scale in the wrong direction.
     */
    @NotNull
    GuiArea toVisibleGuiArea() {
        float visibleLeft = Math.max(this.left, 0.0F);
        float visibleTop = Math.max(this.top, 0.0F);
        float visibleRight = Math.min(this.right, this.screenWidth);
        float visibleBottom = Math.min(this.bottom, this.screenHeight);
        // Something that is completely outside of the screen could slide in at any time
        if ((visibleLeft >= visibleRight) || (visibleTop >= visibleBottom)) return this.toGuiArea();
        return new GuiArea(visibleLeft, visibleTop, visibleRight - visibleLeft, visibleBottom - visibleTop);
    }

    /**
     * True if something covers the whole screen. A few small things in the corners don't count, also if the area around them is as big as the screen.
     */
    boolean isFullscreen() {
        return this.fullscreen;
    }

    private boolean coversScreen(float left, float top, float right, float bottom) {
        float visibleWidth = Math.min(right, this.screenWidth) - Math.max(left, 0.0F);
        float visibleHeight = Math.min(bottom, this.screenHeight) - Math.max(top, 0.0F);
        return (visibleWidth >= (this.screenWidth * FULLSCREEN_SIZE)) && (visibleHeight >= (this.screenHeight * FULLSCREEN_SIZE));
    }

    static boolean isFullscreen(@NotNull GuiArea area, int screenWidth, int screenHeight) {
        return (area.width() >= (screenWidth * FULLSCREEN_SIZE)) && (area.height() >= (screenHeight * FULLSCREEN_SIZE));
    }

    /**
     * Returns everything that is needed to {@link #start} again after a restart.
     */
    @NotNull
    PartPlace toPlace() {
        return PartPlace.of(this.toVisibleGuiArea(), this.screenWidth, this.screenHeight);
    }

    /**
     * If the window got another size since the content was there, this returns where it most likely is now.
     *
     * @param area what one of the other methods returned
     */
    @NotNull
    GuiArea moveToScreen(@NotNull GuiArea area, int newScreenWidth, int newScreenHeight) {
        if ((newScreenWidth == this.screenWidth) && (newScreenHeight == this.screenHeight)) return area;
        return PartPlace.of(area, this.screenWidth, this.screenHeight).moveToScreen(newScreenWidth, newScreenHeight);
    }

}
