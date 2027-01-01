package de.keksuccino.persephone.hud.find;

import org.jetbrains.annotations.NotNull;

/**
 * A rectangle that grows with everything that gets added to it.
 */
final class Area {

    private float left;
    private float top;
    private float right;
    private float bottom;

    Area() {
        this.clear();
    }

    void clear() {
        this.left = this.top = Float.POSITIVE_INFINITY;
        this.right = this.bottom = Float.NEGATIVE_INFINITY;
    }

    boolean isEmpty() {
        return this.left > this.right;
    }

    void add(float left, float top, float right, float bottom) {
        this.left = Math.min(this.left, left);
        this.top = Math.min(this.top, top);
        this.right = Math.max(this.right, right);
        this.bottom = Math.max(this.bottom, bottom);
    }

    /**
     * True if the gap between both is not bigger than that, in both directions.
     */
    boolean isNear(@NotNull Area other, float maxGap) {
        return ((this.left - other.right) <= maxGap) && ((other.left - this.right) <= maxGap) && ((this.top - other.bottom) <= maxGap) && ((other.top - this.bottom) <= maxGap);
    }

}
