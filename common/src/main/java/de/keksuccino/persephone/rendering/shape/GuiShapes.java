package de.keksuccino.persephone.rendering.shape;

import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.GuiShaderColor;
import de.keksuccino.persephone.rendering.TextureSamplers;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2f;

/**
 * Draws rectangles, circles, lines and textures with smooth edges and sizes that don't have to be whole numbers.
 *
 * <pre>{@code
 * GuiShapes.rect(graphics, x, y, width, height, 4.0F, 0xFF303030);
 * GuiShapes.circleOutline(graphics, centerX, centerY, 10.0F, 1.0F, 0xFFFFFFFF);
 * GuiShapes.texture(graphics, texture, x, y, width, height, 4.0F);
 * // Gradients, shadows, pie charts, squircles and combinations of everything
 * GuiShapes.render(graphics, x, y, width, height, BUTTON_STYLE);
 * }</pre>
 *
 * <p>The pose and the scissor work like for everything else, so shapes can also be moved, scaled, rotated, tilted and mirrored. The smooth edges are always about one pixel of the window wide, no
 * matter how big the shape gets drawn. {@link GuiShaderColor} tints everything. Shapes without a size get ignored.</p>
 *
 * <p>All colors are ARGB, so {@code 0xFFFFFF} is invisible.</p>
 */
public final class GuiShapes {

    private GuiShapes() {
    }

    /**
     * @param radius how round the corners are, 0 for sharp corners
     */
    public static void rect(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, int color) {
        rect(graphics, x, y, width, height, CornerRadii.all(radius), color);
    }

    public static void rect(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull CornerRadii corners, int color) {
        render(graphics, x, y, width, height, ShapeStyle.filled(color).withCorners(corners));
    }

    /**
     * @param radius how round the outer corners are, 0 for sharp corners. To put an outline around a rectangle with round corners, add the thickness to its radius.
     * @param thickness the outline is inside of the area
     */
    public static void rectOutline(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, float thickness, int color) {
        rectOutline(graphics, x, y, width, height, CornerRadii.all(radius), thickness, color);
    }

    /**
     * @param corners the outer corners. To put an outline around a rectangle with round corners, use its corners with {@link CornerRadii#grow(float)} and the thickness.
     * @param thickness the outline is inside of the area
     */
    public static void rectOutline(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull CornerRadii corners, float thickness, int color) {
        render(graphics, x, y, width, height, ShapeStyle.outlined(thickness, color).withCorners(corners));
    }

    public static void circle(@NotNull GuiGraphicsExtractor graphics, float centerX, float centerY, float radius, int color) {
        ellipse(graphics, centerX - radius, centerY - radius, radius * 2.0F, radius * 2.0F, color);
    }

    /**
     * @param radius the outer radius, the outline is inside of the circle
     */
    public static void circleOutline(@NotNull GuiGraphicsExtractor graphics, float centerX, float centerY, float radius, float thickness, int color) {
        ellipseOutline(graphics, centerX - radius, centerY - radius, radius * 2.0F, radius * 2.0F, thickness, color);
    }

    /**
     * Fills the area with an ellipse, which is a circle if the width and the height are the same.
     */
    public static void ellipse(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color) {
        render(graphics, x, y, width, height, ShapeStyle.filled(color).withEllipse());
    }

    /**
     * @param thickness the outline is inside of the area
     */
    public static void ellipseOutline(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float thickness, int color) {
        render(graphics, x, y, width, height, ShapeStyle.outlined(thickness, color).withEllipse());
    }

    /**
     * Draws a line in any direction, see {@link #renderLine}. For horizontal and vertical lines that should start at an exact pixel, use {@link #rect} instead.
     *
     * @param thickness half of it is on each side of the points
     */
    public static void line(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, float thickness, int color) {
        renderLine(graphics, x1, y1, x2, y2, thickness, ShapeStyle.filled(color));
    }

    /**
     * Stretches the texture to the size of the area.
     *
     * @param radius how round the corners are, 0 for sharp corners
     */
    public static void texture(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float width, float height, float radius) {
        render(graphics, x, y, width, height, ShapeStyle.textured(texture).withCorners(radius));
    }

    /**
     * Stretches the texture to the size of the area.
     *
     * @param tint gets multiplied with the colors of the texture, {@code 0xFFFFFFFF} changes nothing
     */
    public static void texture(@NotNull GuiGraphicsExtractor graphics, @NotNull Identifier texture, float x, float y, float width, float height, @NotNull CornerRadii corners, int tint) {
        render(graphics, x, y, width, height, ShapeStyle.textured(texture).withCorners(corners).withFill(tint));
    }

    /**
     * Draws a shape that fills the area. Only its shadow can be outside of it.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, @NotNull ShapeStyle style) {
        renderClipped(graphics, x, y, width, height, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, style);
    }

    /**
     * Same as {@link #render}, but only draws the part of the shape inside of the clip area. Unlike with a scissor, the clip area doesn't get rounded to whole GUI units and follows the rotation of
     * the pose. If multiple parts of the same shape share an edge, there is no gap between them, for example for the highlighted entries of a list with round corners.
     */
    public static void renderClipped(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float clipMinX, float clipMinY, float clipMaxX, float clipMaxY, @NotNull ShapeStyle style) {
        if (!canRender(width, height, style)) return;
        float centerX = x + (width * 0.5F);
        float centerY = y + (height * 0.5F);
        Matrix3x2f pose = new Matrix3x2f(graphics.pose()).translate(centerX, centerY);
        submit(graphics, pose, width, height, clipMinX - centerX, clipMinY - centerY, clipMaxX - centerX, clipMaxY - centerY, style);
    }

    /**
     * Draws the shape as a line from the first to the second point. The left side of the style is at the first point, so {@link ShapeStyle#withHorizontalGradient} runs along the line. Use
     * {@link CornerRadii#FULL} for round ends.
     *
     * @param thickness half of it is on each side of the points
     */
    public static void renderLine(@NotNull GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, float thickness, @NotNull ShapeStyle style) {
        float directionX = x2 - x1;
        float directionY = y2 - y1;
        float length = (float)Math.sqrt((directionX * directionX) + (directionY * directionY));
        if (!canRender(length, thickness, style)) return;
        directionX /= length;
        directionY /= length;
        Matrix3x2f pose = new Matrix3x2f(graphics.pose()).mul(new Matrix3x2f(directionX, directionY, -directionY, directionX, (x1 + x2) * 0.5F, (y1 + y2) * 0.5F));
        submit(graphics, pose, length, thickness, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, style);
    }

    private static boolean canRender(float width, float height, @NotNull ShapeStyle style) {
        // Also false for NaN
        return (width > 0.0F) && (height > 0.0F) && style.isVisible();
    }

    /**
     * @param pose maps offsets from the center of the shape to the screen
     * @param clipLeft the clip area is relative to the center of the shape too
     */
    private static void submit(@NotNull GuiGraphicsExtractor graphics, @NotNull Matrix3x2f pose, float width, float height, float clipLeft, float clipTop, float clipRight, float clipBottom, @NotNull ShapeStyle style) {
        TextureSetup textureSetup = (style.texture != null) ? createTextureSetup(style.texture) : TextureSetup.noTexture();
        ShapeRenderState state = ShapeRenderState.create(pose, width, height, clipLeft, clipTop, clipRight, clipBottom, style, GuiShaderColor.get(), textureSetup, (float)GuiScale.get(), GuiElements.getScissor(graphics));
        if (state != null) GuiElements.add(graphics, state);
    }

    @NotNull
    private static TextureSetup createTextureSetup(@NotNull Identifier texture) {
        TextureHandle handle = Minecraft.getInstance().getTextureManager().getTexture(texture);
        // Repeating textures would show a bit of their opposite side at the edges of the shape
        return TextureSetup.singleTexture(handle.textureView(), TextureSamplers.clampToEdge(handle.sampler()));
    }

}
