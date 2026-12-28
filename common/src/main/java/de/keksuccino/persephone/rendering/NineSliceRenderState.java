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
 * Draws all pieces of a {@link NineSlice} as a single element. Minecraft compares every new element with the ones that are already there, so one element per piece would be a lot slower.
 *
 * @param columns see {@link NineSlice#getColumns(float, float)}
 * @param rows see {@link NineSlice#getRows(float, float)}
 */
record NineSliceRenderState(@NotNull GuiPipeline pipeline, @NotNull TextureSetup textureSetup, @NotNull Matrix3x2f pose, float @NotNull [] columns, float @NotNull [] rows, int color, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    @Override
    public void buildVertices(@NotNull VertexConsumer consumer) {
        for (int row = 0; row < this.rows.length; row += NineSlice.VALUES_PER_PIECE) {
            float minY = this.rows[row];
            float maxY = this.rows[row + 1];
            if (maxY <= minY) continue;
            float minV = this.rows[row + 2];
            float maxV = this.rows[row + 3];
            for (int column = 0; column < this.columns.length; column += NineSlice.VALUES_PER_PIECE) {
                float minX = this.columns[column];
                float maxX = this.columns[column + 1];
                if (maxX <= minX) continue;
                float minU = this.columns[column + 2];
                float maxU = this.columns[column + 3];
                consumer.addVertexWith2DPose(this.pose, minX, minY).setUv(minU, minV).setColor(this.color);
                consumer.addVertexWith2DPose(this.pose, minX, maxY).setUv(minU, maxV).setColor(this.color);
                consumer.addVertexWith2DPose(this.pose, maxX, maxY).setUv(maxU, maxV).setColor(this.color);
                consumer.addVertexWith2DPose(this.pose, maxX, minY).setUv(maxU, minV).setColor(this.color);
            }
        }
    }

}
