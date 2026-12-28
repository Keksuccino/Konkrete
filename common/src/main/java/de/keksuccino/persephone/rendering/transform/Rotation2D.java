package de.keksuccino.persephone.rendering.transform;

/**
 * A 2x2 matrix that shape shaders use to turn a pixel back into a rotated or tilted shape: {@code x' = m00 * x + m01 * y} and {@code y' = m10 * x + m11 * y}.
 * The Y axis points up, like in the coordinates of a fragment shader. See {@link GuiTransform#shapeRotation()}.
 */
public record Rotation2D(float m00, float m01, float m10, float m11) {

    public static final Rotation2D IDENTITY = new Rotation2D(1.0F, 0.0F, 0.0F, 1.0F);

    public boolean isIdentity() {
        return (this.m00 == 1.0F) && (this.m01 == 0.0F) && (this.m10 == 0.0F) && (this.m11 == 1.0F);
    }

}
