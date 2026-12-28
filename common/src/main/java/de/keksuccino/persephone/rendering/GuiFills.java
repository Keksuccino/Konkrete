package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.render.TextureSetup;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2f;

/**
 * Fills areas of the GUI. In contrast to {@link GuiGraphicsExtractor#fill(int, int, int, int, int)}, the coordinates can have decimals.
 *
 * <p>Edges are hard, so a pixel either is completely filled or not at all. Colors are ARGB, see {@link DrawableColor#argb()}. Areas can have a negative size, which doesn't change how they look.</p>
 */
public final class GuiFills {

    private GuiFills() {
    }

    public static void fill(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, int color) {
        fill(graphics, x1, y1, x2, y2, color, color, color, color);
    }

    public static void fillGradientVertical(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, int topColor, int bottomColor) {
        fill(graphics, x1, y1, x2, y2, topColor, bottomColor, bottomColor, topColor);
    }

    public static void fillGradientHorizontal(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, int leftColor, int rightColor) {
        fill(graphics, x1, y1, x2, y2, leftColor, leftColor, rightColor, rightColor);
    }

    private static void fill(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, int topLeftColor, int bottomLeftColor, int bottomRightColor, int topRightColor) {
        // The GPU doesn't draw the back of a rectangle, which is what a rectangle with a negative size shows
        float minX = Math.min(x1, x2);
        float minY = Math.min(y1, y2);
        float maxX = Math.max(x1, x2);
        float maxY = Math.max(y1, y2);
        GuiElements.add(graphics, new FloatRectangleRenderState(GuiPipeline.DEFAULT, TextureSetup.noTexture(), new Matrix3x2f(graphics.pose()), minX, minY, maxX, maxY, topLeftColor, bottomLeftColor, bottomRightColor, topRightColor, GuiElements.getScissor(graphics)));
    }

}
