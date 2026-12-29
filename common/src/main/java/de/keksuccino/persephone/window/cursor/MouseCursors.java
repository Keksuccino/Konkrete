package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.cursor.CursorType;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinCursorType;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import de.keksuccino.persephone.window.OffscreenTestClient;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLMouse;

/**
 * Selects what the mouse cursor looks like.
 *
 * <pre>{@code
 * if (this.isHovered()) MouseCursors.selectForFrame(StandardCursor.RESIZE_HORIZONTAL);
 * }</pre>
 *
 * <p>Selected cursors always win over the ones of vanilla, and also show up if the player turned off cursor changes in the options. For cursors that should follow that option and the rules of
 * vanilla, use {@code GuiGraphicsExtractor#requestCursor} with {@link MouseCursor#getType()}.</p>
 *
 * <p>Nothing has to get reset. As soon as nobody selects a cursor anymore, the mouse has the one of vanilla again. If multiple cursors get selected for the same frame, the last one wins.
 * All methods have to get called in the main thread.</p>
 */
public final class MouseCursors {

    @Nullable private static CursorType frameCursor;
    @Nullable private static CursorType tickCursor;
    private static boolean tickCursorRenewed;

    static {
        ClientHooks.TICK_END.register(MouseCursors::endTick);
    }

    private MouseCursors() {
    }

    /**
     * Shows the cursor in the current frame only, so call it in every frame for as long as it should be visible. For code that runs in every frame, like everything that renders. Code that only runs
     * in every tick needs {@link #selectForTick(MouseCursor)}, otherwise the cursor flickers.
     *
     * <p>If multiple cursors get selected for the same frame, the last one wins, and all of them win over the ones for ticks.</p>
     */
    public static void selectForFrame(@NotNull MouseCursor cursor) {
        selectForFrame(cursor.getType());
    }

    /**
     * Shows the cursor in the current frame only, so call it in every frame for as long as it should be visible. For code that runs in every frame, like everything that renders. Code that only runs
     * in every tick needs {@link #selectForTick(CursorType)}, otherwise the cursor flickers.
     *
     * <p>If multiple cursors get selected for the same frame, the last one wins, and all of them win over the ones for ticks.</p>
     */
    public static void selectForFrame(@NotNull CursorType cursor) {
        frameCursor = cursor;
    }

    /**
     * Shows the cursor until a tick ends without selecting it again, so call it in every tick for as long as it should be visible. Cursors that get selected for single frames with
     * {@link #selectForFrame(MouseCursor)} win over it.
     */
    public static void selectForTick(@NotNull MouseCursor cursor) {
        selectForTick(cursor.getType());
    }

    /**
     * Shows the cursor until a tick ends without selecting it again, so call it in every tick for as long as it should be visible. Cursors that get selected for single frames with
     * {@link #selectForFrame(CursorType)} win over it.
     */
    public static void selectForTick(@NotNull CursorType cursor) {
        tickCursor = cursor;
        tickCursorRenewed = true;
    }

    /**
     * The cursor that the mouse has right now, no matter if vanilla or a mod selected it. {@link StandardCursor#of(CursorType)} tells which cursor of the system it is.
     *
     * @return NULL if other code changed the cursor directly through SDL, like embedded browsers do.
     */
    @Nullable
    public static CursorType getActive() {
        CursorType cursor = ((AccessorMixinWindow)(Object)Minecraft.getInstance().getWindow()).get_currentCursor_Persephone();
        return isActive(cursor) ? cursor : null;
    }

    /**
     * Gets called by the game in every frame, after everything had the chance to select a cursor. Never call this yourself.
     *
     * @param current The last cursor that vanilla set.
     * @return The cursor to use instead of the one of vanilla, or NULL if nobody selected one.
     */
    @ApiStatus.Internal
    @Nullable
    public static CursorType takeSelected(@NotNull CursorType current) {
        CursorType selected = (frameCursor != null) ? frameCursor : tickCursor;
        frameCursor = null;
        // Vanilla skips cursors it already set, so without this, the selected one wouldn't come back after other code changed the cursor directly through SDL
        if ((selected == current) && !isActive(selected)) selected.select();
        return selected;
    }

    static void endTick() {
        if (!tickCursorRenewed) tickCursor = null;
        tickCursorRenewed = false;
    }

    private static boolean isActive(@NotNull CursorType cursor) {
        // The real cursor never changes there, see MixinCursorType
        if (OffscreenTestClient.isEnabled()) return true;
        long handle = ((AccessorMixinCursorType)cursor).get_handle_Persephone();
        return SDLMouse.SDL_GetCursor() == ((handle != 0L) ? handle : SDLMouse.SDL_GetDefaultCursor());
    }

}
