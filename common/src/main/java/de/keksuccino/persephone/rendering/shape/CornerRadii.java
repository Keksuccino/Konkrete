package de.keksuccino.persephone.rendering.shape;

import org.jetbrains.annotations.NotNull;

/**
 * How round each corner of a rectangle is, in GUI units. Negative radii and NaN count as 0.
 *
 * <p>Radii that are too big for a rectangle are fine: everything that renders rounded rectangles uses {@link #clamp(float, float)} first.</p>
 *
 * <p>Instances never change, so keep the ones you need often in a constant instead of creating them in every frame.</p>
 */
public record CornerRadii(float topLeft, float topRight, float bottomRight, float bottomLeft) {

    /** Sharp corners. */
    public static final CornerRadii NONE = new CornerRadii(0.0F, 0.0F, 0.0F, 0.0F);

    /** As round as the size allows, so squares become circles and all other rectangles become pills. */
    public static final CornerRadii FULL = all(Float.POSITIVE_INFINITY);

    public CornerRadii {
        // Written this way, it also catches NaN
        topLeft = (topLeft > 0.0F) ? topLeft : 0.0F;
        topRight = (topRight > 0.0F) ? topRight : 0.0F;
        bottomRight = (bottomRight > 0.0F) ? bottomRight : 0.0F;
        bottomLeft = (bottomLeft > 0.0F) ? bottomLeft : 0.0F;
    }

    @NotNull
    public static CornerRadii all(float radius) {
        return (radius > 0.0F) ? new CornerRadii(radius, radius, radius, radius) : NONE;
    }

    @NotNull
    public static CornerRadii top(float radius) {
        return (radius > 0.0F) ? new CornerRadii(radius, radius, 0.0F, 0.0F) : NONE;
    }

    @NotNull
    public static CornerRadii bottom(float radius) {
        return (radius > 0.0F) ? new CornerRadii(0.0F, 0.0F, radius, radius) : NONE;
    }

    @NotNull
    public static CornerRadii left(float radius) {
        return (radius > 0.0F) ? new CornerRadii(radius, 0.0F, 0.0F, radius) : NONE;
    }

    @NotNull
    public static CornerRadii right(float radius) {
        return (radius > 0.0F) ? new CornerRadii(0.0F, radius, radius, 0.0F) : NONE;
    }

    /**
     * True if all corners are sharp.
     */
    public boolean isNone() {
        return (this.topLeft == 0.0F) && (this.topRight == 0.0F) && (this.bottomRight == 0.0F) && (this.bottomLeft == 0.0F);
    }

    /**
     * True if all corners have the same radius.
     */
    public boolean isUniform() {
        return (this.topLeft == this.topRight) && (this.topLeft == this.bottomRight) && (this.topLeft == this.bottomLeft);
    }

    @NotNull
    public CornerRadii scale(float factor) {
        if ((factor == 1.0F) || this.isNone()) {
            return this;
        }
        return new CornerRadii(this.topLeft * factor, this.topRight * factor, this.bottomRight * factor, this.bottomLeft * factor);
    }

    /**
     * Limits every radius to half of the shorter side, so the corners of a rectangle with this size never overlap.
     */
    @NotNull
    public CornerRadii clamp(float width, float height) {
        float max = Math.max(0.0F, Math.min(width, height) * 0.5F);
        if ((this.topLeft <= max) && (this.topRight <= max) && (this.bottomRight <= max) && (this.bottomLeft <= max)) {
            return this;
        }
        return new CornerRadii(Math.min(this.topLeft, max), Math.min(this.topRight, max), Math.min(this.bottomRight, max), Math.min(this.bottomLeft, max));
    }

    /**
     * Makes every radius bigger (or smaller with a negative amount), for a rectangle that is bigger by this amount on every side and should have corners that run parallel to the ones of this
     * rectangle. Sharp corners stay sharp.
     */
    @NotNull
    public CornerRadii grow(float amount) {
        if ((amount == 0.0F) || this.isNone()) {
            return this;
        }
        return new CornerRadii(growRadius(this.topLeft, amount), growRadius(this.topRight, amount), growRadius(this.bottomRight, amount), growRadius(this.bottomLeft, amount));
    }

    /**
     * Swaps the left and the right corners.
     */
    @NotNull
    public CornerRadii flipHorizontally() {
        return this.isUniform() ? this : new CornerRadii(this.topRight, this.topLeft, this.bottomLeft, this.bottomRight);
    }

    /**
     * Swaps the top and the bottom corners.
     */
    @NotNull
    public CornerRadii flipVertically() {
        return this.isUniform() ? this : new CornerRadii(this.bottomLeft, this.bottomRight, this.topRight, this.topLeft);
    }

    private static float growRadius(float radius, float amount) {
        return (radius > 0.0F) ? (radius + amount) : 0.0F;
    }

}
