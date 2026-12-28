package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;

/**
 * Tints all textures and sprites that get drawn to the GUI, including the ones of vanilla widgets, which makes it possible to change the color or the opacity of things that have no parameter for that.
 *
 * <pre>{@code
 * GuiShaderColor.runWith(DrawableColor.WHITE.withOpacity(0.5F).argb(), () -> graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height));
 * }</pre>
 *
 * <p>Filled areas, text and items don't get tinted. The color goes back to white at the start of every frame, and it only exists in the main thread.</p>
 */
public final class GuiShaderColor {

    private static final int NO_COLOR = -1;

    private static int color = NO_COLOR;

    static {
        ClientHooks.FRAME_START.register(GuiShaderColor::reset);
    }

    private GuiShaderColor() {
    }

    /**
     * Stays active until {@link #reset()} or the next call. Use {@link #runWith(int, Runnable)} if possible, which can't be forgotten to reset.
     */
    public static void set(int argb) {
        color = argb;
    }

    /**
     * Stays active until {@link #reset()} or the next call. Use {@link #runWith(int, Runnable)} if possible, which can't be forgotten to reset.
     */
    public static void set(@NotNull DrawableColor color) {
        set(color.argb());
    }

    public static void reset() {
        color = NO_COLOR;
    }

    /**
     * White ({@code -1}) if there is no tint.
     */
    public static int get() {
        return color;
    }

    /**
     * Tints a color. {@link GuiTextures} and all methods of Minecraft that draw textures already do this, so only call it for your own render states.
     */
    public static int apply(int argb) {
        // White doesn't change anything, in both directions
        return ARGB.multiply(argb, color);
    }

    /**
     * Runs the action with the color on top of the current one and restores the current one afterwards.
     */
    public static void runWith(int argb, @NotNull Runnable action) {
        int previous = color;
        color = ARGB.multiply(argb, previous);
        try {
            action.run();
        } finally {
            color = previous;
        }
    }

}
