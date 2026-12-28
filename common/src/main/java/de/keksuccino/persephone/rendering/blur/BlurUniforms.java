package de.keksuccino.persephone.rendering.blur;

import com.mojang.blaze3d.buffers.Std140Builder;
import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.shape.CornerRadii;
import de.keksuccino.persephone.rendering.transform.Rotation2D;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The uniform blocks of the blur shaders. The order of everything here has to match the blocks in the shaders.
 */
final class BlurUniforms {

    /** More corners than a scissor can get from a few rotated scissors in each other. If it still has more, the rest of them doesn't cut the area. */
    static final int MAX_CLIP_EDGES = 8;
    /** The size of the biggest block in bytes. */
    static final int MAX_SIZE = (7 + MAX_CLIP_EDGES) * 16;

    private BlurUniforms() {
    }

    /**
     * {@code GaussianInfo} in {@code blur_gaussian.fsh}.
     */
    record Gaussian(float directionX, float directionY, @NotNull BlurKernel kernel) implements DynamicGpuDataStorage.DynamicGpuData {

        @Override
        public void write(@NotNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer).putVec4(this.directionX, this.directionY, this.kernel.sigma(), this.kernel.taps());
        }

    }

    /**
     * {@code CompositeInfo} in {@code blur_composite.fsh}. The shader works in pixels of the framebuffer, with the origin at the bottom left.
     */
    record Composite(@NotNull BlurArea area, @NotNull BlurKernel kernel, double guiScale, int targetWidth, int targetHeight) implements DynamicGpuDataStorage.DynamicGpuData {

        @Override
        public void write(@NotNull ByteBuffer buffer) {
            BlurStyle style = this.area.style();
            float halfWidth = (float)(this.area.halfWidth() * this.guiScale);
            float halfHeight = (float)(this.area.halfHeight() * this.guiScale);
            float styleScale = (float)(this.area.scale() * this.guiScale);
            CornerRadii corners = style.corners().scale(styleScale).clamp(halfWidth * 2.0F, halfHeight * 2.0F);
            Rotation2D rotation = this.area.rotation();
            ScissorShape clip = this.area.scissorShape();
            int clipEdges = (clip != null) ? Math.min(clip.getCornerCount(), MAX_CLIP_EDGES) : 0;

            Std140Builder builder = Std140Builder.intoBuffer(buffer);
            builder.putVec4(this.toPixelX(this.area.centerX()), this.toPixelY(this.area.centerY()), halfWidth, halfHeight);
            builder.putVec4(corners.bottomLeft(), corners.bottomRight(), corners.topRight(), corners.topLeft());
            builder.putVec4(rotation.m00(), rotation.m01(), rotation.m10(), rotation.m11());
            putColor(builder, style.tint());
            putColor(builder, style.headerTint());
            builder.putVec4(style.ellipseExponent(), style.headerHeight() * styleScale, style.opacity(), this.kernel.strength());
            builder.putVec4(this.targetWidth, this.targetHeight, this.kernel.levelScale(), clipEdges);
            if (clip != null) this.putClipEdges(builder, clip, clipEdges);
        }

        /**
         * Writes every edge as a line equation that returns the distance of a pixel to the edge, negative on the inner side.
         */
        private void putClipEdges(@NotNull Std140Builder builder, @NotNull ScissorShape clip, int count) {
            int corners = clip.getCornerCount();
            float centerX = 0.0F;
            float centerY = 0.0F;
            for (int i = 0; i < corners; i++) {
                centerX += this.toPixelX(clip.getCornerX(i)) / corners;
                centerY += this.toPixelY(clip.getCornerY(i)) / corners;
            }
            for (int i = 0; i < count; i++) {
                int next = (i + 1) % corners;
                float startX = this.toPixelX(clip.getCornerX(i));
                float startY = this.toPixelY(clip.getCornerY(i));
                float edgeX = this.toPixelX(clip.getCornerX(next)) - startX;
                float edgeY = this.toPixelY(clip.getCornerY(next)) - startY;
                float length = Math.max((float)Math.hypot(edgeX, edgeY), 1.0E-6F);
                // The corners can go in both directions, but the center is always inside
                float side = ((((centerY - startY) * edgeX) - ((centerX - startX) * edgeY)) >= 0.0F) ? -1.0F : 1.0F;
                float normalX = -edgeY * side / length;
                float normalY = edgeX * side / length;
                builder.putVec4(normalX, normalY, -((normalX * startX) + (normalY * startY)), 0.0F);
            }
        }

        private float toPixelX(float x) {
            return (float)(x * this.guiScale);
        }

        private float toPixelY(float y) {
            return (float)(this.targetHeight - (y * this.guiScale));
        }

        private static void putColor(@NotNull Std140Builder builder, int color) {
            builder.putVec4(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color), ARGB.alphaFloat(color));
        }

    }

}
