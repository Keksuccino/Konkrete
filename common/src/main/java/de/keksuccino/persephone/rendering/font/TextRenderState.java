package de.keksuccino.persephone.rendering.font;

import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.persephone.rendering.GuiElements;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * All parts of one text or icon that use the same texture. One element per text instead of one per character means a lot less work for the GUI renderer, and the characters of a text can't end up on different layers.
 *
 * @param quads see {@link TextMesh.Batch}
 */
record TextRenderState(@NotNull Matrix3x2f pose, @NotNull TextureSetup textureSetup, @NotNull float[] quads, @NotNull int[] colors, float minX, float minY, float maxX, float maxY, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {

    @NotNull
    static TextRenderState create(@NotNull Matrix3x2fc pose, @NotNull TextureSetup textureSetup, @NotNull TextMesh.Batch batch, @Nullable ScreenRectangle scissor) {
        return new TextRenderState(new Matrix3x2f(pose), textureSetup, batch.copyQuads(), batch.copyColors(), batch.minX(), batch.minY(), batch.maxX(), batch.maxY(), scissor, GuiElements.getBounds(pose, batch.minX(), batch.minY(), batch.maxX(), batch.maxY(), scissor));
    }

    @NotNull
    TextRenderState withScissor(@Nullable ScreenRectangle scissor) {
        return new TextRenderState(this.pose, this.textureSetup, this.quads, this.colors, this.minX, this.minY, this.maxX, this.maxY, scissor, GuiElements.getBounds(this.pose, this.minX, this.minY, this.maxX, this.maxY, scissor));
    }

    @Override
    public void buildVertices(@NotNull VertexConsumer consumer) {
        for (int i = 0; i < this.colors.length; i++) {
            int offset = i * TextMesh.FLOATS_PER_QUAD;
            float x0 = this.quads[offset];
            float y0 = this.quads[offset + 1];
            float x1 = this.quads[offset + 2];
            float y1 = this.quads[offset + 3];
            float u0 = this.quads[offset + 4];
            float v0 = this.quads[offset + 5];
            float u1 = this.quads[offset + 6];
            float v1 = this.quads[offset + 7];
            int color = this.colors[i];
            consumer.addVertexWith2DPose(this.pose, x0, y0).setUv(u0, v0).setColor(color);
            consumer.addVertexWith2DPose(this.pose, x0, y1).setUv(u0, v1).setColor(color);
            consumer.addVertexWith2DPose(this.pose, x1, y1).setUv(u1, v1).setColor(color);
            consumer.addVertexWith2DPose(this.pose, x1, y0).setUv(u1, v0).setColor(color);
        }
    }

    @Override
    @NotNull
    public GuiPipeline pipeline() {
        return GuiPipeline.TEXTURED;
    }

}
