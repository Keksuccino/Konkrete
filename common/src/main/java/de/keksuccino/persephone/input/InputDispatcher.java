package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;
import java.util.List;

/**
 * Passes the input of the game to the listeners of {@link InputHooks}. Gets called by mixins, never call this yourself.
 *
 * <p>Every input goes through the same three steps: One of the {@code start} methods runs the listeners that come before the game, {@link #trackScreen(InputEvent, boolean)} remembers
 * what the open screen did with it, and {@link #finish(InputEvent)} runs the listeners that come after the game. The {@code start} methods return NULL if nobody listens to that
 * kind of input, so nothing gets created for it, and the other two steps then do nothing.</p>
 */
@ApiStatus.Internal
public final class InputDispatcher {

    private InputDispatcher() {
    }

    @Nullable
    public static KeyInputEvent startKey(int action, @NotNull KeyEvent event) {
        InputHook<KeyInputEvent> hook = (action == InputConstants.RELEASE) ? InputHooks.KEY_RELEASE : InputHooks.KEY_PRESS;
        return hook.isUnused() ? null : hook.start(new KeyInputEvent(getScreen(), event));
    }

    @Nullable
    public static CharacterInputEvent startCharacter(long windowHandle, @NotNull CharacterEvent event) {
        if (InputHooks.CHARACTER.isUnused() || !isGameWindow(windowHandle)) return null;
        return InputHooks.CHARACTER.start(new CharacterInputEvent(getScreen(), event));
    }

    @Nullable
    public static MouseButtonInputEvent startMouseButton(int action, @NotNull MouseButtonInfo button) {
        InputHook<MouseButtonInputEvent> hook = (action == InputConstants.RELEASE) ? InputHooks.MOUSE_RELEASE : InputHooks.MOUSE_PRESS;
        return hook.isUnused() ? null : hook.start(new MouseButtonInputEvent(getScreen(), MouseInput.getX(), MouseInput.getY(), button));
    }

    /**
     * @param windowDeltaX the distance in window coordinates.
     * @param windowDeltaY the distance in window coordinates.
     */
    @Nullable
    public static MouseMoveInputEvent startMouseMove(double windowDeltaX, double windowDeltaY) {
        if (InputHooks.MOUSE_MOVE.isUnused()) return null;
        return InputHooks.MOUSE_MOVE.start(new MouseMoveInputEvent(getScreen(), MouseInput.getX(), MouseInput.getY(), MouseInput.windowToGuiX(windowDeltaX), MouseInput.windowToGuiY(windowDeltaY)));
    }

    /**
     * @param windowDeltaX the distance in window coordinates.
     * @param windowDeltaY the distance in window coordinates.
     */
    @Nullable
    public static MouseDragInputEvent startMouseDrag(@NotNull MouseButtonInfo button, double windowDeltaX, double windowDeltaY) {
        if (InputHooks.MOUSE_DRAG.isUnused()) return null;
        return InputHooks.MOUSE_DRAG.start(new MouseDragInputEvent(getScreen(), MouseInput.getX(), MouseInput.getY(), button, MouseInput.windowToGuiX(windowDeltaX), MouseInput.windowToGuiY(windowDeltaY)));
    }

    @Nullable
    public static MouseScrollInputEvent startMouseScroll(double deltaX, double deltaY) {
        if (InputHooks.MOUSE_SCROLL.isUnused()) return null;
        return InputHooks.MOUSE_SCROLL.start(new MouseScrollInputEvent(getScreen(), MouseInput.getX(), MouseInput.getY(), deltaX, deltaY));
    }

    @Nullable
    public static FileDropInputEvent startFileDrop(@NotNull List<Path> files) {
        if (InputHooks.FILE_DROP.isUnused() || files.isEmpty()) return null;
        return InputHooks.FILE_DROP.start(new FileDropInputEvent(getScreen(), FileDrag.getX(), FileDrag.getY(), files));
    }

    /**
     * Has to get called when the screen got the input.
     *
     * @return the given result of the screen.
     */
    public static boolean trackScreen(@Nullable InputEvent event, boolean handled) {
        if (event != null) {
            event.reachedScreen = true;
            event.handledByScreen = handled;
        }
        return handled;
    }

    public static boolean isConsumed(@Nullable InputEvent event) {
        return (event != null) && event.isConsumed();
    }

    public static void finish(@Nullable InputEvent event) {
        if ((event != null) && !event.isConsumed()) event.hook.finish(event);
    }

    public static void loseFocus() {
        MouseInput.releaseAll();
        if (!InputHooks.FOCUS_LOST.isUnused()) finish(InputHooks.FOCUS_LOST.start(new InputEvent(null)));
    }

    /**
     * Vanilla's own check, which it does at the start of all methods that handle input.
     */
    public static boolean isGameWindow(long windowHandle) {
        return (windowHandle != 0L) && (windowHandle == Minecraft.getInstance().getWindow().handle());
    }

    @Nullable
    private static Screen getScreen() {
        return Minecraft.getInstance().gui.screen();
    }

}
