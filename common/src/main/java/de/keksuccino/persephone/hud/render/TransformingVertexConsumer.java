package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4fc;

/**
 * Moves vertices on their way into another consumer. Only needed if another mod put an own consumer in front of the buffer, and wants to know where something is on the screen. {@link VertexPatcher} does
 * everything else afterwards.
 */
final class TransformingVertexConsumer implements VertexConsumer {

    private VertexConsumer target;
    private PartTransform transform;

    @NotNull
    TransformingVertexConsumer with(@NotNull VertexConsumer target, @NotNull PartTransform transform) {
        this.target = target;
        this.transform = transform;
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        this.target.addVertex(this.transform.transformX(x, y), this.transform.transformY(x, y), z);
        return this;
    }

    @Override
    public VertexConsumer addVertexWith2DPose(Matrix3x2fc pose, float x, float y) {
        return this.addVertex((pose.m00() * x) + (pose.m10() * y) + pose.m20(), (pose.m01() * x) + (pose.m11() * y) + pose.m21(), 0.0F);
    }

    @Override
    public VertexConsumer addVertex(Matrix4fc pose, float x, float y, float z) {
        return this.addVertex((pose.m00() * x) + (pose.m10() * y) + (pose.m20() * z) + pose.m30(), (pose.m01() * x) + (pose.m11() * y) + (pose.m21() * z) + pose.m31(), (pose.m02() * x) + (pose.m12() * y) + (pose.m22() * z) + pose.m32());
    }

    @Override
    public VertexConsumer setColor(int argb) {
        this.target.setColor(argb);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        this.target.setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        this.target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        this.target.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        this.target.setUv3(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        this.target.setNormal(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        this.target.setLineWidth(width);
        return this;
    }

}
