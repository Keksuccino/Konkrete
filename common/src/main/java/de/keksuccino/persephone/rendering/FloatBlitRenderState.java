package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;

/**
 * A texture on a rectangle, like the one of vanilla, but with decimals as coordinates. {@link GuiTextures} is easier to use.
 *
 * @param pose must not change anymore, so this needs a copy of the pose of the GUI
 */
public record FloatBlitRenderState(@NotNull GuiPipeline pipeline, @NotNull TextureSetup textureSetup, @NotNull Matrix3x2f pose, float minX, float minY, float maxX, float maxY, float minU, float maxU, float minV, float maxV, int color, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    public FloatBlitRenderState(@NotNull GuiPipeline pipeline, @NotNull TextureSetup textureSetup, @NotNull Matrix3x2f pose, float minX, float minY, float maxX, float maxY, float minU, float maxU, float minV, float maxV, int color, @Nullable ScreenRectangle scissorArea) {
        this(pipeline, textureSetup, pose, minX, minY, maxX, maxY, minU, maxU, minV, maxV, color, scissorArea, GuiElements.getBounds(pose, minX, minY, maxX, maxY, scissorArea));
    }

    @Override
    public void buildVertices(@NotNull VertexConsumer consumer) {
        consumer.addVertexWith2DPose(this.pose, this.minX, this.minY).setUv(this.minU, this.minV).setColor(this.color);
        consumer.addVertexWith2DPose(this.pose, this.minX, this.maxY).setUv(this.minU, this.maxV).setColor(this.color);
        consumer.addVertexWith2DPose(this.pose, this.maxX, this.maxY).setUv(this.maxU, this.maxV).setColor(this.color);
        consumer.addVertexWith2DPose(this.pose, this.maxX, this.minY).setUv(this.maxU, this.minV).setColor(this.color);
    }

}
