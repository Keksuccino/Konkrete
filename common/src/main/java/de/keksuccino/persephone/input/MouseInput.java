package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinMouseHandler;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.sdl.SDLMouse;
import java.nio.FloatBuffer;

/**
 * The current state of the mouse. Use {@link InputHooks} to react to clicks, movement and scrolling.
 *
 * <pre>{@code
 * if (MouseInput.isLeftDown() && GeometryUtils.isInRect(MouseInput.getX(), MouseInput.getY(), x, y, width, height)) this.showPressed();
 * }</pre>
 *
 * <p>Mouse buttons are the {@code MOUSE_BUTTON_} constants in {@link InputConstants}. They start at 1, and the right button is 3, because the middle one is 2.</p>
 */
public final class MouseInput {

    /** SDL reports the state of all buttons as one bit per button, so there can't be more. */
    private static final int MAX_BUTTONS = 32;
    private static final int COUNTED_BUTTONS = InputConstants.MOUSE_BUTTON_8;

    private static final ClickRate[] CLICK_RATES = new ClickRate[COUNTED_BUTTONS];

    /** One bit per button in the same format SDL uses: the first bit is button 1. */
    private static volatile int pressedButtons;

    static {
        for (int i = 0; i < COUNTED_BUTTONS; i++) {
            CLICK_RATES[i] = new ClickRate();
        }
    }

    private MouseInput() {
    }

    /**
     * Checks if a mouse button is held right now. Also works if a screen, an overlay or another mod handled the click. Buttons count as released as soon as the window loses its focus.
     *
     * @param button one of the {@code MOUSE_BUTTON_} constants in {@link InputConstants}.
     */
    public static boolean isDown(int button) {
        return (pressedButtons & getButtonBit(button)) != 0;
    }

    public static boolean isLeftDown() {
        return isDown(InputConstants.MOUSE_BUTTON_LEFT);
    }

    public static boolean isRightDown() {
        return isDown(InputConstants.MOUSE_BUTTON_RIGHT);
    }

    public static boolean isMiddleDown() {
        return isDown(InputConstants.MOUSE_BUTTON_MIDDLE);
    }

    /**
     * True while the mouse controls the camera and the cursor is hidden, like in a world without an open screen.
     */
    public static boolean isGrabbed() {
        return Minecraft.getInstance().mouseHandler.isMouseGrabbed();
    }

    /**
     * Returns the position in GUI units, like the ones of widgets, with fractions.
     *
     * <p>This is the exact position on the screen. Vanilla calculates it with the rounded up size of the GUI, so near the right and bottom edges of the window, the position
     * that screens get can be up to 1 unit higher.</p>
     */
    public static double getX() {
        return windowToGuiX(getWindowX());
    }

    /**
     * Returns the position in GUI units, see {@link #getX()}.
     */
    public static double getY() {
        return windowToGuiY(getWindowY());
    }

    /**
     * Returns the position in the coordinates the system uses for the window. On displays with a high pixel density, this is not the same as pixels.
     */
    public static double getWindowX() {
        return ((AccessorMixinMouseHandler)Minecraft.getInstance().mouseHandler).get_xpos_Persephone();
    }

    /**
     * Returns the position in the coordinates the system uses for the window, see {@link #getWindowX()}.
     */
    public static double getWindowY() {
        return ((AccessorMixinMouseHandler)Minecraft.getInstance().mouseHandler).get_ypos_Persephone();
    }

    /**
     * Converts a horizontal position or distance from window coordinates to GUI units.
     */
    public static double windowToGuiX(double windowX) {
        Window window = Minecraft.getInstance().getWindow();
        return toGuiUnits(windowX, window.getWidth(), window.getScreenWidth(), GuiScale.get());
    }

    /**
     * Converts a vertical position or distance from window coordinates to GUI units.
     */
    public static double windowToGuiY(double windowY) {
        Window window = Minecraft.getInstance().getWindow();
        return toGuiUnits(windowY, window.getHeight(), window.getScreenHeight(), GuiScale.get());
    }

    // Minimized windows can have a size of 0
    static double toGuiUnits(double windowPosition, int pixels, int windowSize, double guiScale) {
        return (windowSize > 0) ? (windowPosition * pixels / windowSize / guiScale) : 0.0D;
    }

    /**
     * Returns how often the button got pressed in the last second. Works for the buttons 1 to 8, and returns 0 for all other ones.
     */
    public static int getClicksPerSecond(int button) {
        return ((button >= 1) && (button <= COUNTED_BUTTONS)) ? CLICK_RATES[button - 1].count(System.nanoTime()) : 0;
    }

    /**
     * Returns the name of the button in the language of the user, for example "Left Button".
     */
    @NotNull
    public static Component getName(int button) {
        return InputConstants.Type.MOUSE.getOrCreate(button).getDisplayName();
    }

    /**
     * Creates an event at the current position with the modifiers that are held right now, for example to pass a click on to a widget.
     */
    @NotNull
    public static MouseButtonEvent createEvent(int button) {
        return createEvent(getX(), getY(), button);
    }

    /**
     * Creates an event with the modifiers that are held right now, for example to pass a click on to a widget.
     */
    @NotNull
    public static MouseButtonEvent createEvent(double x, double y, int button) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, KeyInput.getModifiers()));
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void trackButton(int button, int action) {
        int bit = getButtonBit(button);
        if (action == InputConstants.RELEASE) {
            pressedButtons &= ~bit;
            return;
        }
        pressedButtons |= bit;
        if ((button >= 1) && (button <= COUNTED_BUTTONS)) CLICK_RATES[button - 1].add(System.nanoTime());
    }

    /**
     * Gets called by the game, never call this yourself.
     *
     * <p>Vanilla throws away all waiting input while it loads a world, so the release of a button that got pressed before is lost. SDL still knows the real state.
     * This only removes buttons, because a press that got thrown away should stay ignored.</p>
     */
    @ApiStatus.Internal
    public static void removeReleasedButtons() {
        if (pressedButtons != 0) pressedButtons &= SDLMouse.SDL_GetMouseState((FloatBuffer)null, (FloatBuffer)null);
    }

    static void releaseAll() {
        pressedButtons = 0;
    }

    private static int getButtonBit(int button) {
        return ((button >= 1) && (button <= MAX_BUTTONS)) ? (1 << (button - 1)) : 0;
    }

}
