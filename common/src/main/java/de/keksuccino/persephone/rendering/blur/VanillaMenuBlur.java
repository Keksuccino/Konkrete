package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The blur that vanilla puts behind the menus.
 *
 * <p>Vanilla can only blur once per frame, and the game crashes if two screens try it in the same frame. So if you render a screen inside of another one, do it with {@link #runWithout(Runnable)}, and use
 * {@link #render(GuiGraphicsExtractor, float, float, float, float)} for everything that should look the same but can't use the blur of vanilla.</p>
 */
public final class VanillaMenuBlur {

    /** One of these pixels blurs the same as 1.5 pixels of {@link GuiBlur}, because vanilla blurs three times in a row with the same radius. */
    private static final float RADIUS_FACTOR = 1.5F;

    private static int blockDepth;

    private VanillaMenuBlur() {
    }

    /**
     * The radius for {@link BlurStyle} that looks like the blur of vanilla, with the strength the player chose in the accessibility settings. 0 if the player turned it off.
     */
    public static float getRadius() {
        return (float)(Minecraft.getInstance().options.getMenuBackgroundBlurriness() * RADIUS_FACTOR / GuiScale.get());
    }

    /**
     * Blurs an area like vanilla would do it, as often per frame as you want. Does nothing if the player turned the menu blur off.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height) {
        GuiBlur.render(graphics, x, y, width, height, BlurStyle.of(getRadius()));
    }

    /**
     * Runs the action right away and ignores everything in it that wants to use the blur of vanilla. Only call this in the render thread.
     */
    public static void runWithout(@NotNull Runnable action) {
        blockDepth++;
        try {
            action.run();
        } finally {
            blockDepth--;
        }
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static boolean isBlocked() {
        return blockDepth > 0;
    }

}
