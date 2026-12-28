package de.keksuccino.persephone.rendering.icon;

import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2f;

/**
 * How something differs from its normal look for one moment of an {@link IconAnimation}.
 *
 * @param x how far it is moved to the right, in GUI units
 * @param y how far it is moved down, in GUI units
 * @param rotation in degrees, clockwise around the center
 * @param scaleX 1 is the normal width
 * @param scaleY 1 is the normal height
 * @param opacity from 0 to 1, gets multiplied with the opacity it already has
 */
public record IconTransform(float x, float y, float rotation, float scaleX, float scaleY, float opacity) {

    /** Doesn't change anything. */
    public static final IconTransform NONE = new IconTransform(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);

    @NotNull
    public static IconTransform move(float x, float y) {
        return new IconTransform(x, y, 0.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * @param rotation in degrees, clockwise
     */
    @NotNull
    public static IconTransform rotate(float rotation) {
        return new IconTransform(0.0F, 0.0F, rotation, 1.0F, 1.0F, 1.0F);
    }

    @NotNull
    public static IconTransform scale(float scale) {
        return new IconTransform(0.0F, 0.0F, 0.0F, scale, scale, 1.0F);
    }

    @NotNull
    public static IconTransform fade(float opacity) {
        return new IconTransform(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, opacity);
    }

    /**
     * Combines both transforms.
     */
    @NotNull
    public IconTransform with(@NotNull IconTransform other) {
        if (other == NONE) return this;
        if (this == NONE) return other;
        return new IconTransform(this.x + other.x, this.y + other.y, this.rotation + other.rotation, this.scaleX * other.scaleX, this.scaleY * other.scaleY, this.opacity * other.opacity);
    }

    /**
     * Applies everything except for the opacity to the pose of the GUI, so it works for everything that can get drawn. Push the pose before and pop it afterwards.
     *
     * @param centerX the center of what gets drawn
     * @param centerY the center of what gets drawn
     */
    public void applyTo(@NotNull Matrix3x2f pose, float centerX, float centerY) {
        pose.translate(centerX + this.x, centerY + this.y);
        if (this.rotation != 0.0F) pose.rotate((float)Math.toRadians(this.rotation));
        if ((this.scaleX != 1.0F) || (this.scaleY != 1.0F)) pose.scale(this.scaleX, this.scaleY);
        pose.translate(-centerX, -centerY);
    }

}
