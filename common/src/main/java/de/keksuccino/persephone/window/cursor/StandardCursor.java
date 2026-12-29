package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLMouse;
import java.util.function.Supplier;

/**
 * The cursors of the system. If a system doesn't have one of them, it shows a similar one or the arrow.
 */
public enum StandardCursor implements MouseCursor {

    ARROW(SDLMouse.SDL_SYSTEM_CURSOR_DEFAULT, () -> CursorType.DEFAULT),
    /** For text that can get edited or selected. */
    TEXT(SDLMouse.SDL_SYSTEM_CURSOR_TEXT, () -> CursorTypes.IBEAM),
    WAIT(SDLMouse.SDL_SYSTEM_CURSOR_WAIT),
    CROSSHAIR(SDLMouse.SDL_SYSTEM_CURSOR_CROSSHAIR, () -> CursorTypes.CROSSHAIR),
    /** Something loads, but the player can go on. */
    PROGRESS(SDLMouse.SDL_SYSTEM_CURSOR_PROGRESS),
    /** An arrow in both directions, for the top left and bottom right corner. */
    RESIZE_NWSE(SDLMouse.SDL_SYSTEM_CURSOR_NWSE_RESIZE),
    /** An arrow in both directions, for the top right and bottom left corner. */
    RESIZE_NESW(SDLMouse.SDL_SYSTEM_CURSOR_NESW_RESIZE),
    /** An arrow in both directions, for the left and right edge. */
    RESIZE_HORIZONTAL(SDLMouse.SDL_SYSTEM_CURSOR_EW_RESIZE, () -> CursorTypes.RESIZE_EW),
    /** An arrow in both directions, for the top and bottom edge. */
    RESIZE_VERTICAL(SDLMouse.SDL_SYSTEM_CURSOR_NS_RESIZE, () -> CursorTypes.RESIZE_NS),
    /** For things that can move in all directions. */
    MOVE(SDLMouse.SDL_SYSTEM_CURSOR_MOVE, () -> CursorTypes.RESIZE_ALL),
    NOT_ALLOWED(SDLMouse.SDL_SYSTEM_CURSOR_NOT_ALLOWED, () -> CursorTypes.NOT_ALLOWED),
    /** For links, buttons and everything else that is clickable. */
    POINTING_HAND(SDLMouse.SDL_SYSTEM_CURSOR_POINTER, () -> CursorTypes.POINTING_HAND),
    /** Only for the top left corner. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_NWSE}, which is the better choice if it should always look the same. */
    RESIZE_TOP_LEFT(SDLMouse.SDL_SYSTEM_CURSOR_NW_RESIZE),
    /** Only for the top edge. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_VERTICAL}, which is the better choice if it should always look the same. */
    RESIZE_TOP(SDLMouse.SDL_SYSTEM_CURSOR_N_RESIZE),
    /** Only for the top right corner. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_NESW}, which is the better choice if it should always look the same. */
    RESIZE_TOP_RIGHT(SDLMouse.SDL_SYSTEM_CURSOR_NE_RESIZE),
    /** Only for the right edge. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_HORIZONTAL}, which is the better choice if it should always look the same. */
    RESIZE_RIGHT(SDLMouse.SDL_SYSTEM_CURSOR_E_RESIZE),
    /** Only for the bottom right corner. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_NWSE}, which is the better choice if it should always look the same. */
    RESIZE_BOTTOM_RIGHT(SDLMouse.SDL_SYSTEM_CURSOR_SE_RESIZE),
    /** Only for the bottom edge. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_VERTICAL}, which is the better choice if it should always look the same. */
    RESIZE_BOTTOM(SDLMouse.SDL_SYSTEM_CURSOR_S_RESIZE),
    /** Only for the bottom left corner. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_NESW}, which is the better choice if it should always look the same. */
    RESIZE_BOTTOM_LEFT(SDLMouse.SDL_SYSTEM_CURSOR_SW_RESIZE),
    /** Only for the left edge. Some systems show an arrow in one direction for it, others the same one as {@link #RESIZE_HORIZONTAL}, which is the better choice if it should always look the same. */
    RESIZE_LEFT(SDLMouse.SDL_SYSTEM_CURSOR_W_RESIZE);

    private static final StandardCursor[] VALUES = values();

    private final int shape;
    private final Supplier<CursorType> typeSupplier;
    @Nullable private CursorType type;

    /**
     * For cursors that vanilla doesn't have.
     */
    StandardCursor(int shape) {
        this.shape = shape;
        this.typeSupplier = () -> CursorType.createStandardCursor(shape, this.name(), CursorType.DEFAULT);
    }

    StandardCursor(int shape, @NotNull Supplier<CursorType> vanillaType) {
        this.shape = shape;
        this.typeSupplier = vanillaType;
    }

    @Override
    @NotNull
    public CursorType getType() {
        if (this.type == null) {
            RenderSystem.assertOnRenderThread();
            this.type = this.typeSupplier.get();
        }
        return this.type;
    }

    /**
     * Also works for standard cursors that vanilla and other mods created.
     *
     * @return NULL if it's no cursor of the system.
     */
    @Nullable
    public static StandardCursor of(@NotNull CursorType type) {
        return (type == CursorType.DEFAULT) ? ARROW : ((StandardCursorHolder)type).getStandardCursor_Persephone();
    }

    /**
     * @param shape One of the {@code SDL_SYSTEM_CURSOR} constants of {@link SDLMouse}.
     */
    @ApiStatus.Internal
    @Nullable
    public static StandardCursor ofShape(int shape) {
        for (StandardCursor cursor : VALUES) {
            if (cursor.shape == shape) return cursor;
        }
        return null;
    }

}
