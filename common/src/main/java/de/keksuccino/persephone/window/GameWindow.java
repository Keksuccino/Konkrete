package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.sdl.SDLVideo;

/**
 * Everything about the game window that {@link Window} doesn't offer itself. It already has the handle, the focus, the minimized state, and the size in pixels and GUI units.
 * See {@link WindowTitle}, {@link WindowIcon} and {@link GuiScale} for the other parts of the window.
 *
 * <p>All methods have to get called in the main thread. Sizes and positions are in the units of the system, the same ones as in {@link Window#getScreenWidth()} and {@link Window#getX()}.
 * On screens with a high resolution, these can be bigger than a pixel. The window changes a bit later, not right away.</p>
 */
public final class GameWindow {

    private GameWindow() {
    }

    /**
     * True if the window really is in fullscreen right now, the option in the video settings can already be ahead of that.
     */
    public static boolean isFullscreen() {
        return accessor().get_fullscreen_Persephone();
    }

    /**
     * Switches at the start of the next frame, and then also updates and saves the option in the video settings.
     */
    public static void setFullscreen(boolean fullscreen) {
        window().setFullscreen(fullscreen);
    }

    /**
     * In fullscreen, the window gets this size when it leaves it. Maximized windows go back to normal first.
     *
     * @param width At least {@value Window#MIN_WINDOW_WIDTH}, smaller values get raised.
     * @param height At least {@value Window#MIN_WINDOW_HEIGHT}, smaller values get raised.
     */
    public static void setSize(int width, int height) {
        AccessorMixinWindow accessor = accessor();
        // Vanilla uses this size when it leaves fullscreen
        accessor.invoke_setWindowedSize_Persephone(width, height);
        if (isFullscreen()) return;
        if (isMaximized()) restore();
        SDLVideo.SDL_SetWindowSize(window().handle(), accessor.get_windowedWidth_Persephone(), accessor.get_windowedHeight_Persephone());
    }

    /**
     * In fullscreen, the window gets this position when it leaves it. Does nothing on systems that don't let programs move their windows, like Linux with Wayland.
     */
    public static void setPosition(int x, int y) {
        AccessorMixinWindow accessor = accessor();
        // Vanilla uses this position when it leaves fullscreen
        accessor.set_windowedX_Persephone(x);
        accessor.set_windowedY_Persephone(y);
        if (!isFullscreen()) SDLVideo.SDL_SetWindowPosition(window().handle(), x, y);
    }

    /**
     * Moves the window to the center of the monitor it is on, see {@link #setPosition(int, int)}.
     */
    public static void center() {
        Monitor monitor = window().findBestMonitor();
        if (monitor == null) return;
        AccessorMixinWindow accessor = accessor();
        setPosition(monitor.x() + ((monitor.w() - accessor.get_windowedWidth_Persephone()) / 2), monitor.y() + ((monitor.h() - accessor.get_windowedHeight_Persephone()) / 2));
    }

    public static boolean isMaximized() {
        return (SDLVideo.SDL_GetWindowFlags(window().handle()) & SDLVideo.SDL_WINDOW_MAXIMIZED) != 0L;
    }

    public static void maximize() {
        if (!OffscreenTestClient.isEnabled()) SDLVideo.SDL_MaximizeWindow(window().handle());
    }

    public static void minimize() {
        if (!OffscreenTestClient.isEnabled()) SDLVideo.SDL_MinimizeWindow(window().handle());
    }

    /**
     * Brings minimized and maximized windows back to their normal size.
     */
    public static void restore() {
        if (!OffscreenTestClient.isEnabled()) SDLVideo.SDL_RestoreWindow(window().handle());
    }

    /**
     * Lets the icon in the taskbar or Dock blink or bounce until the player goes back to the game, for example when something that takes long is done. Does nothing if the window has the focus.
     */
    public static void requestAttention() {
        if (!OffscreenTestClient.isEnabled() && !window().isFocused()) SDLVideo.SDL_FlashWindow(window().handle(), SDLVideo.SDL_FLASH_UNTIL_FOCUSED);
    }

    @NotNull
    private static Window window() {
        return Minecraft.getInstance().getWindow();
    }

    @NotNull
    private static AccessorMixinWindow accessor() {
        return (AccessorMixinWindow)(Object)window();
    }

}
