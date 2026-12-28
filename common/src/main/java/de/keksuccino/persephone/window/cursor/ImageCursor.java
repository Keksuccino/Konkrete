package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinCursorType;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.sdl.SDLSurface;
import org.lwjgl.sdl.SDL_Surface;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A mouse cursor made from an image.
 *
 * <pre>{@code
 * ImageCursor cursor = ImageCursor.load(Identifier.fromNamespaceAndPath("mymod", "textures/sword_cursor.png"), 0, 0);
 * // In every frame in which it should be visible
 * MouseCursors.selectForFrame(cursor);
 * // When it's not needed anymore
 * cursor.close();
 * }</pre>
 *
 * <p>The hotspot is the pixel of the image that points at things, counted from the top left corner. Hotspots outside of the image get moved to its edge.
 * Images can have any size, but some systems can't show big ones. Up to 64x64 works everywhere.</p>
 *
 * <p>Cursors have to get created in the main thread. They are native objects, so close the ones you don't need anymore. All other ones get closed when the game closes.</p>
 */
public final class ImageCursor implements MouseCursor, AutoCloseable {

    private final CursorType type;
    private final ClientHook.Listener shutdownListener;

    private ImageCursor(long handle) {
        this.type = AccessorMixinCursorType.create_Persephone("image", handle);
        this.shutdownListener = ClientHooks.onShutdown(this::destroy);
    }

    /**
     * @param image Stays open and can get closed right after this.
     */
    @NotNull
    public static ImageCursor create(@NotNull NativeImage image, int hotspotX, int hotspotY) throws IOException {
        RenderSystem.assertOnRenderThread();
        SDL_Surface surface = AccessorMixinWindow.invoke_createIconSurface_Persephone(image);
        if (surface == null) throw new IOException("Failed to read the image of a mouse cursor: " + SDLError.SDL_GetError());
        long handle;
        try {
            handle = SDLMouse.SDL_CreateColorCursor(surface, Math.clamp(hotspotX, 0, image.getWidth() - 1), Math.clamp(hotspotY, 0, image.getHeight() - 1));
        } finally {
            SDLSurface.SDL_DestroySurface(surface);
        }
        if (handle == 0L) throw new IOException("Failed to create a mouse cursor: " + SDLError.SDL_GetError());
        return new ImageCursor(handle);
    }

    /**
     * @param in A PNG image. Gets closed.
     */
    @NotNull
    public static ImageCursor load(@NotNull InputStream in, int hotspotX, int hotspotY) throws IOException {
        try (NativeImage image = NativeImage.read(in)) {
            return create(image, hotspotX, hotspotY);
        }
    }

    /**
     * @param file A PNG image.
     */
    @NotNull
    public static ImageCursor load(@NotNull Path file, int hotspotX, int hotspotY) throws IOException {
        return load(Files.newInputStream(file), hotspotX, hotspotY);
    }

    /**
     * @param resource A PNG image, with the full path, like {@code textures/cursor.png}.
     */
    @NotNull
    public static ImageCursor load(@NotNull Identifier resource, int hotspotX, int hotspotY) throws IOException {
        return load(Minecraft.getInstance().getResourceManager().open(resource), hotspotX, hotspotY);
    }

    /**
     * Closed cursors still have a type, but it only shows the normal arrow.
     */
    @Override
    @NotNull
    public CursorType getType() {
        return this.type;
    }

    public boolean isClosed() {
        return ((AccessorMixinCursorType)this.type).get_handle_Persephone() == 0L;
    }

    /**
     * Can get called from every thread, and multiple times. If the mouse has this cursor right now, it goes back to the normal arrow.
     */
    @Override
    public void close() {
        if (!RenderSystem.isOnRenderThread()) {
            ClientExecutor.INSTANCE.execute(this::close);
            return;
        }
        this.shutdownListener.remove();
        this.destroy();
    }

    private void destroy() {
        AccessorMixinCursorType accessor = (AccessorMixinCursorType)this.type;
        long handle = accessor.get_handle_Persephone();
        if (handle == 0L) return;
        // Vanilla and other mods can still have the type, and SDL can give the same handle to a new cursor. 0 is the normal arrow, so the type stays safe to use.
        accessor.set_handle_Persephone(0L);
        // Also switches to the normal arrow if this is the current cursor
        SDLMouse.SDL_DestroyCursor(handle);
    }

}
