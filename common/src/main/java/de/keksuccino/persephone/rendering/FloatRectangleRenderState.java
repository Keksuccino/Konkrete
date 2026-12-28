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
 * A filled rectangle, like the one of vanilla, but with decimals as coordinates and a color for every corner. {@link GuiFills} is easier to use.
 *
 * <p>The GPU draws two triangles that meet in the diagonal from the top left to the bottom right corner, so gradients only look smooth if they run along one axis.</p>
 *
 * @param pose must not change anymore, so this needs a copy of the pose of the GUI
 */
public record FloatRectangleRenderState(@NotNull GuiPipeline pipeline, @NotNull TextureSetup textureSetup, @NotNull Matrix3x2f pose, float minX, float minY, float maxX, float maxY, int topLeftColor, int bottomLeftColor, int bottomRightColor, int topRightColor, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    public FloatRectangleRenderState(@NotNull GuiPipeline pipeline, @NotNull TextureSetup textureSetup, @NotNull Matrix3x2f pose, float minX, float minY, float maxX, float maxY, int topLeftColor, int bottomLeftColor, int bottomRightColor, int topRightColor, @Nullable ScreenRectangle scissorArea) {
        this(pipeline, textureSetup, pose, minX, minY, maxX, maxY, topLeftColor, bottomLeftColor, bottomRightColor, topRightColor, scissorArea, GuiElements.getBounds(pose, minX, minY, maxX, maxY, scissorArea));
    }

    @Override
    public void buildVertices(@NotNull VertexConsumer consumer) {
        consumer.addVertexWith2DPose(this.pose, this.minX, this.minY).setColor(this.topLeftColor);
        consumer.addVertexWith2DPose(this.pose, this.minX, this.maxY).setColor(this.bottomLeftColor);
        consumer.addVertexWith2DPose(this.pose, this.maxX, this.maxY).setColor(this.bottomRightColor);
        consumer.addVertexWith2DPose(this.pose, this.maxX, this.minY).setColor(this.topRightColor);
    }

}
