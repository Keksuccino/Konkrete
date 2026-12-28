package de.keksuccino.persephone.input;

import org.jetbrains.annotations.ApiStatus;

/**
 * Files that get dragged over the window from outside of the game but didn't get dropped yet, for example to highlight the area they can get dropped on. The system doesn't tell which files it are.
 *
 * <pre>{@code
 * boolean highlighted = FileDrag.isActive() && GeometryUtils.isInRect(FileDrag.getX(), FileDrag.getY(), x, y, width, height);
 * // To get the files when they get dropped
 * InputHooks.FILE_DROP.before(event -> {
 *     if (!event.isInArea(x, y, width, height)) return;
 *     this.importFiles(event.getFiles());
 *     event.consume();
 * });
 * }</pre>
 */
public final class FileDrag {

    private static volatile boolean active;
    private static volatile boolean positionKnown;
    private static volatile double windowX;
    private static volatile double windowY;

    private FileDrag() {
    }

    public static boolean isActive() {
        return active;
    }

    /**
     * Not all systems tell where files get dragged. If the position is not known, {@link #getX()} and {@link #getY()} return the position of the mouse, which often doesn't change during the drag.
     */
    public static boolean isPositionKnown() {
        return positionKnown;
    }

    /**
     * Returns the position of the current drag in GUI units, or of the last one if there is none right now.
     */
    public static double getX() {
        return positionKnown ? MouseInput.windowToGuiX(windowX) : MouseInput.getX();
    }

    /**
     * Returns the position of the current drag in GUI units, or of the last one if there is none right now.
     */
    public static double getY() {
        return positionKnown ? MouseInput.windowToGuiY(windowY) : MouseInput.getY();
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void start() {
        positionKnown = false;
        active = true;
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void move(double newWindowX, double newWindowY) {
        windowX = newWindowX;
        windowY = newWindowY;
        positionKnown = true;
    }

    /**
     * Gets called by the game when the files got dropped or left the window, never call this yourself. The position has to stay known, because the game handles the drop after this.
     */
    @ApiStatus.Internal
    public static void stop() {
        active = false;
    }

}
