package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;

/**
 * Tints what gets drawn to the GUI, also by vanilla widgets, which makes it possible to change the color or the opacity of things that have no parameter for that.
 *
 * <pre>{@code
 * GuiShaderColor.runWith(DrawableColor.WHITE.withOpacity(0.5F).argb(), () -> graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height));
 * }</pre>
 *
 * <ul>
 *     <li><b>Gets tinted:</b> all textures and sprites, no matter if Minecraft or {@link GuiTextures} draws them, and everything from {@link de.keksuccino.persephone.rendering.shape.GuiShapes} and
 *     {@link de.keksuccino.persephone.rendering.icon.Icon}.</li>
 *     <li><b>Stays as it is:</b> {@code graphics.fill}, {@link GuiFills}, all text, items and other 3D models, {@link de.keksuccino.persephone.rendering.blur.GuiBlur} and
 *     {@link de.keksuccino.persephone.rendering.glsl.GlslShader}. So a tinted vanilla button still has its normal label.</li>
 * </ul>
 *
 * <p>The color goes back to white at the start of every frame. Only use this in the main thread.</p>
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
     * Tints all textures, shapes and icons that get drawn from now on, until {@link #reset()}, the next call or the start of the next frame. Replaces the current tint instead of combining both.
     *
     * <p>If possible, use {@link #runWith(int, Runnable)} instead. It always restores the old tint, while a forgotten reset also tints everything that other code draws later in the frame.</p>
     *
     * @param argb gets multiplied with all of their colors, including the alpha channel. Integers without alpha, like {@code 0xFFFFFF}, make them invisible.
     */
    public static void set(int argb) {
        color = argb;
    }

    /**
     * Tints all textures, shapes and icons that get drawn from now on, until {@link #reset()}, the next call or the start of the next frame. Replaces the current tint instead of combining both.
     *
     * <p>If possible, use {@link #runWith(int, Runnable)} instead. It always restores the old tint, while a forgotten reset also tints everything that other code draws later in the frame.</p>
     */
    public static void set(@NotNull DrawableColor color) {
        set(color.argb());
    }

    public static void reset() {
        color = NO_COLOR;
    }

    /**
     * The current tint as ARGB color. White ({@code -1}) if there is none.
     */
    public static int get() {
        return color;
    }

    /**
     * Multiplies the color with the current tint. Everything that gets tinted already does this on its own, so only call it for your own render states, or the tint gets applied twice.
     */
    public static int apply(int argb) {
        // White doesn't change anything, in both directions
        return ARGB.multiply(argb, color);
    }

    /**
     * Tints all textures, shapes and icons that the action draws, on top of the current tint. Restores the current tint afterwards, also if the action throws an exception.
     *
     * @param argb gets multiplied with all of their colors, including the alpha channel. Integers without alpha, like {@code 0xFFFFFF}, make them invisible.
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
