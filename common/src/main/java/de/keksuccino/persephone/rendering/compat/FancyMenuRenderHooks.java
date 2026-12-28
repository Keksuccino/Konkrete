package de.keksuccino.persephone.rendering.compat;

import net.minecraft.client.gui.render.GuiRenderer;
import java.lang.reflect.Method;

/**
 * FancyMenu versions that don't use Persephone have their own hook in the GUI renderer to run actions between draws.
 */
public final class FancyMenuRenderHooks {

    /**
     * True if FancyMenu runs its own actions inside of {@code GuiRenderer#executeDrawRange}. It finds the right moment by comparing indices of draws, so it would skip actions if it never sees
     * a part of the draws, even if that part is empty. Without FancyMenu's hook, empty parts must get skipped, because each of them costs a render pass.
     */
    public static final boolean NEED_EMPTY_DRAW_RANGES = hasOwnHook();

    private FancyMenuRenderHooks() {
    }

    private static boolean hasOwnHook() {
        for (Method method : GuiRenderer.class.getDeclaredMethods()) {
            if (method.getName().endsWith("executeDrawRange_FancyMenu")) return true;
        }
        return false;
    }

}
