package de.keksuccino.persephone.input;

import org.jetbrains.annotations.ApiStatus;

/**
 * Files that the user drags over the window from outside of the game but didn't drop yet, for example to highlight the area they can get dropped on. The system only tells which files these are when
 * they get dropped, see {@link InputHooks#FILE_DROP}.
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

    /**
     * True while the user drags files over the window. Already false again when the listeners of {@link InputHooks#FILE_DROP} run.
     */
    public static boolean isActive() {
        return active;
    }

    /**
     * True if the system told where the files are. Not all systems do that, and the position also is unknown for a moment after every drag starts. Until then, {@link #getX()} and {@link #getY()}
     * return the position of the mouse, which often doesn't change during the drag.
     *
     * <p>Keeps its value after the files got dropped, so it also works in listeners of {@link InputHooks#FILE_DROP}.</p>
     */
    public static boolean isPositionKnown() {
        return positionKnown;
    }

    /**
     * Returns the horizontal position of the current drag in GUI units, or of the last one if there is none right now. If the system doesn't tell the position, this is the one of the mouse, which
     * often stays where it was before the drag, see {@link #isPositionKnown()}.
     */
    public static double getX() {
        return positionKnown ? MouseInput.windowToGuiX(windowX) : MouseInput.getX();
    }

    /**
     * Returns the vertical position of the current drag in GUI units, or of the last one if there is none right now. If the system doesn't tell the position, this is the one of the mouse, which often
     * stays where it was before the drag, see {@link #isPositionKnown()}.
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
