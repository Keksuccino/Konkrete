package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import de.keksuccino.persephone.rendering.shape.GuiShapes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;

/**
 * Blurs parts of the screen, like frosted glass, for example behind a window or a widget. Works in all screens, widgets and in the HUD.
 *
 * <pre>{@code
 * private static final BlurStyle BACKGROUND = BlurStyle.of(4.0F).withCorners(6.0F).withTint(0x26000000);
 *
 * GuiBlur.render(graphics, x, y, width, height, BACKGROUND);
 * // Render the content of the window after that
 * }</pre>
 *
 * <p>An area blurs everything that got rendered before it, also other blurred areas and the world. Everything that gets rendered after it stays sharp. The pose and the scissor of the graphics
 * work like for everything else, so areas can also be moved, scaled, rotated and tilted.</p>
 *
 * <p>Every area needs several passes on the GPU, no matter how small it is, so better use one area for a whole list than one per entry. Its size and its radius matter much less. Without any areas,
 * this costs nothing, and a few seconds after the last one, it also needs no memory on the GPU anymore.</p>
 *
 * <p>For outlines and shadows, render a shape of {@link GuiShapes} with the same corners.</p>
 */
public final class GuiBlur {

    private GuiBlur() {
    }

    /**
     * Blurs an area. Areas without a size and styles that change nothing get ignored.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull BlurStyle style) {
        ScreenRectangle scissor = GuiElements.getScissor(graphics);
        BlurArea area = BlurArea.of(graphics.pose(), x, y, width, height, style, scissor, ScissorShapes.getShape(scissor));
        if (area == null) return;
        // Minecraft sorts the elements of a stratum if they don't overlap, but the blur also reads what is right next to the area. With its own stratum, everything before the area is really below it.
        graphics.nextStratum();
        GuiElements.add(graphics, area);
        graphics.nextStratum();
    }

}
