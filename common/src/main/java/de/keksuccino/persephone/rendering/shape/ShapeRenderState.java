package de.keksuccino.persephone.rendering.shape;

import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.rendering.GuiElements;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryUtil;

/**
 * One quad that covers the shape and its shadow. The shader calculates everything else for each pixel.
 *
 * @param pose maps offsets from the center of the shape to the screen. The state owns it, so it must not change anymore.
 * @param left the edges of the quad are offsets from the center of the shape
 * @param corners must already fit into the shape
 * @param shadowDeviation the standard deviation of the blur
 * @param tint gets multiplied with all colors of the style
 */
record ShapeRenderState(@NotNull Matrix3x2f pose, float left, float top, float right, float bottom, float width, float height, @NotNull CornerRadii corners, float shadowDeviation, @NotNull ShapeStyle style, int tint, @NotNull TextureSetup textureSetup, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    // Where the values start that are the same for all vertices, after the position on the screen (3 floats) and in the shape (2 floats)
    private static final int SHARED_DATA_OFFSET = 20;
    private static final int PLAIN_VERTEX_SIZE = ShapePipelines.PLAIN_FORMAT.getVertexSize();
    private static final int TEXTURED_VERTEX_SIZE = ShapePipelines.TEXTURED_FORMAT.getVertexSize();
    // How far a blurred edge reaches, relative to the standard deviation of the blur. shape.fsh has the same number.
    private static final float SHADOW_REACH = 2.6458F;
    // In pixels, so shadows without a blur still have smooth edges
    private static final float MIN_SHADOW_DEVIATION = 0.3F;
    // Below this, the pose shows the shape exactly from the side, so there is nothing to see
    private static final float MIN_RELATIVE_DETERMINANT = 1.0E-6F;

    /**
     * @param clipLeft the edges of the clip area are offsets from the center of the shape. Without a clip area, they are infinite.
     * @param shaderColor gets multiplied with all colors of the style
     * @param guiScale how many pixels a GUI unit has
     * @return NULL if nothing of the shape is visible
     */
    @Nullable
    static ShapeRenderState create(@NotNull Matrix3x2f pose, float width, float height, float clipLeft, float clipTop, float clipRight, float clipBottom, @NotNull ShapeStyle style, int shaderColor, @NotNull TextureSetup textureSetup, float guiScale, @Nullable ScreenRectangle scissor) {
        int tint = DrawableColor.multiplyOpacity(shaderColor, style.opacity);
        if ((tint >>> 24) == 0) return null;
        float axisX = (float)Math.sqrt((pose.m00() * pose.m00()) + (pose.m01() * pose.m01()));
        float axisY = (float)Math.sqrt((pose.m10() * pose.m10()) + (pose.m11() * pose.m11()));
        float determinant = Math.abs((pose.m00() * pose.m11()) - (pose.m10() * pose.m01()));
        // Written this way, it also catches NaN
        if (!(determinant > (axisX * axisY * MIN_RELATIVE_DETERMINANT))) return null;
        // How far an edge has to move in the space of the shape to move by one pixel on the screen. If the shape is tilted, this is more than the length of the axes suggests.
        float pixelX = axisY / (determinant * guiScale);
        float pixelY = axisX / (determinant * guiScale);

        float left = width * -0.5F;
        float top = height * -0.5F;
        float right = width * 0.5F;
        float bottom = height * 0.5F;
        float shadowDeviation = 0.0F;
        if (style.hasShadow()) {
            // Two standard deviations are what CSS calls the blur radius
            shadowDeviation = Math.max(style.shadowBlur * 0.5F, MIN_SHADOW_DEVIATION * Math.min(pixelX, pixelY));
            float reach = (shadowDeviation * SHADOW_REACH) + style.shadowSpread;
            left = Math.min(left, (width * -0.5F) + style.shadowOffsetX - reach);
            top = Math.min(top, (height * -0.5F) + style.shadowOffsetY - reach);
            right = Math.max(right, (width * 0.5F) + style.shadowOffsetX + reach);
            bottom = Math.max(bottom, (height * 0.5F) + style.shadowOffsetY + reach);
        }

        float visibleLeft = Math.max(left, clipLeft);
        float visibleTop = Math.max(top, clipTop);
        float visibleRight = Math.min(right, clipRight);
        float visibleBottom = Math.min(bottom, clipBottom);
        if (!(visibleLeft < visibleRight) || !(visibleTop < visibleBottom)) return null;
        // The quad needs an extra pixel on every side for the smooth edges, but the bounds don't contain it. Otherwise, shapes right next to each other would overlap, and Minecraft can't draw overlapping elements at once.
        ScreenRectangle bounds = GuiElements.getBounds(pose, visibleLeft, visibleTop, visibleRight, visibleBottom, scissor);
        if (bounds == null) return null;
        left = Math.max(left - pixelX, clipLeft);
        top = Math.max(top - pixelY, clipTop);
        right = Math.min(right + pixelX, clipRight);
        bottom = Math.min(bottom + pixelY, clipBottom);
        return new ShapeRenderState(pose, left, top, right, bottom, width, height, style.corners.clamp(width, height), shadowDeviation, style, tint, textureSetup, scissor, bounds);
    }

    @Override
    @NotNull
    public GuiPipeline pipeline() {
        return this.isTextured() ? ShapePipelines.TEXTURED : ShapePipelines.PLAIN;
    }

    private boolean isTextured() {
        return this.style.texture != null;
    }

    @Override
    public void buildVertices(@NotNull VertexConsumer consumer) {
        this.writeSharedData(this.addVertex(consumer, this.left, this.top) + SHARED_DATA_OFFSET);
        this.addVertexWithDataOfLast(consumer, this.left, this.bottom);
        this.addVertexWithDataOfLast(consumer, this.right, this.bottom);
        this.addVertexWithDataOfLast(consumer, this.right, this.top);
    }

    private void addVertexWithDataOfLast(@NotNull VertexConsumer consumer, float x, float y) {
        long pointer = this.addVertex(consumer, x, y);
        int vertexSize = this.isTextured() ? TEXTURED_VERTEX_SIZE : PLAIN_VERTEX_SIZE;
        // The vertices of a buffer are always right behind each other, also if adding this one moved the buffer to a bigger one
        MemoryUtil.memCopy(pointer - vertexSize + SHARED_DATA_OFFSET, pointer + SHARED_DATA_OFFSET, vertexSize - SHARED_DATA_OFFSET);
    }

    /**
     * Returns the address of the vertex. The buffer only has methods for the attributes of vanilla, so all others have to get written directly into its memory.
     */
    private long addVertex(@NotNull VertexConsumer consumer, float x, float y) {
        Matrix3x2f pose = this.pose;
        consumer.addVertex((pose.m00() * x) + (pose.m10() * y) + pose.m20(), (pose.m01() * x) + (pose.m11() * y) + pose.m21(), 0.0F);
        long pointer = ((AccessorMixinBufferBuilder)consumer).get_vertexPointer_Persephone();
        MemoryUtil.memPutFloat(pointer + 12L, x);
        MemoryUtil.memPutFloat(pointer + 16L, y);
        return pointer;
    }

    // Has to match the vertex formats in ShapePipelines
    private void writeSharedData(long pointer) {
        ShapeStyle style = this.style;
        boolean onlyOutline = style.hasOutline() && !style.hasFill();
        putFloats(pointer, this.width * 0.5F, this.height * 0.5F, onlyOutline ? -style.outlineThickness : style.outlineThickness, style.ellipseExponent);
        if (style.ellipseExponent > 0.0F) {
            putFloats(pointer + 16L, style.arcMiddle, style.arcHalfLength, 0.0F, 0.0F);
        } else {
            putFloats(pointer + 16L, this.corners.topLeft(), this.corners.topRight(), this.corners.bottomRight(), this.corners.bottomLeft());
        }
        putFloats(pointer + 32L, style.shadowOffsetX, style.shadowOffsetY, this.shadowDeviation, style.shadowSpread);
        this.putColor(pointer + 48L, style.fillTopLeft);
        this.putColor(pointer + 52L, style.fillTopRight);
        this.putColor(pointer + 56L, style.fillBottomRight);
        this.putColor(pointer + 60L, style.fillBottomLeft);
        this.putColor(pointer + 64L, style.outlineColor);
        this.putColor(pointer + 68L, style.shadowColor);
        if (this.isTextured()) putFloats(pointer + 72L, style.minU, style.minV, style.maxU, style.maxV);
    }

    private static void putFloats(long pointer, float x, float y, float z, float w) {
        MemoryUtil.memPutFloat(pointer, x);
        MemoryUtil.memPutFloat(pointer + 4L, y);
        MemoryUtil.memPutFloat(pointer + 8L, z);
        MemoryUtil.memPutFloat(pointer + 12L, w);
    }

    private void putColor(long pointer, int color) {
        // The GPU reads the bytes in the order red, green, blue, alpha, which is ABGR on little-endian systems, and Minecraft doesn't run on others
        MemoryUtil.memPutInt(pointer, ARGB.toABGR(ARGB.multiply(color, this.tint)));
    }

}
