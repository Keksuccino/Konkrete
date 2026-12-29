package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;

/**
 * A rectangle in the units of the font, with Y going up. It's empty if its sides are in the wrong order.
 */
record Area(float left, float bottom, float right, float top) {

    static final Area EMPTY = new Area(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);
    static final Area EVERYWHERE = new Area(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);
    /** Rounding errors, in units of the font. Fonts have around 1000 of them for the size of the text. */
    private static final float TOLERANCE = 0.01F;

    boolean isEmpty() {
        return !((this.left < this.right) && (this.bottom < this.top));
    }

    /**
     * If nothing visible of the other rectangle is outside of this one.
     */
    boolean contains(@NotNull Area other) {
        return (other.left >= (this.left - TOLERANCE)) && (other.bottom >= (this.bottom - TOLERANCE)) && (other.right <= (this.right + TOLERANCE)) && (other.top <= (this.top + TOLERANCE));
    }

    /**
     * If something ends somewhere in every direction. Only such pictures can get drawn.
     */
    boolean isFinite() {
        return Float.isFinite(this.left) && Float.isFinite(this.bottom) && Float.isFinite(this.right) && Float.isFinite(this.top);
    }

    @NotNull
    Area intersect(@NotNull Area other) {
        return new Area(Math.max(this.left, other.left), Math.max(this.bottom, other.bottom), Math.min(this.right, other.right), Math.min(this.top, other.top));
    }

    @NotNull
    Area unite(@NotNull Area other) {
        if (this.isEmpty()) return other;
        if (other.isEmpty()) return this;
        return new Area(Math.min(this.left, other.left), Math.min(this.bottom, other.bottom), Math.max(this.right, other.right), Math.max(this.top, other.top));
    }

}
