package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Only looks at where the vertices are.
 */
final class MeasuringVertexConsumer implements VertexConsumer {

    private float left = Float.POSITIVE_INFINITY;
    private float top = Float.POSITIVE_INFINITY;
    private float right = Float.NEGATIVE_INFINITY;
    private float bottom = Float.NEGATIVE_INFINITY;

    /**
     * Returns the area around all vertices, or NULL if there were none.
     */
    @Nullable
    ScreenRectangle getArea() {
        if (!Float.isFinite(this.right - this.left) || !Float.isFinite(this.bottom - this.top)) return null;
        int x = Mth.floor(this.left);
        int y = Mth.floor(this.top);
        return new ScreenRectangle(x, y, Mth.ceil(this.right) - x, Mth.ceil(this.bottom) - y);
    }

    @Override
    @NotNull
    public VertexConsumer addVertex(float x, float y, float z) {
        this.left = Math.min(this.left, x);
        this.top = Math.min(this.top, y);
        this.right = Math.max(this.right, x);
        this.bottom = Math.max(this.bottom, y);
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setColor(int argb) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }

    @Override
    @NotNull
    public VertexConsumer setLineWidth(float width) {
        return this;
    }

}
