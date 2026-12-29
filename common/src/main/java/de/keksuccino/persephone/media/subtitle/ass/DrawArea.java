package de.keksuccino.persephone.media.subtitle.ass;

/**
 * The part of the screen where something can be visible: the screen itself, and around it as much as blurs and shadows can reach. Only counts for masks that are larger than the screen. All others get drawn completely, so they can get
 * used at every position.
 *
 * @param padding How far it reaches over the edges of the screen. A few steps for everything between, so slowly changing blurs don't need new masks.
 */
record DrawArea(int width, int height, int padding) {

    private static final int PADDING_STEP = 64;

    /**
     * @param reach How many pixels outside of the screen can have an influence on it.
     */
    static DrawArea of(int width, int height, int reach) {
        return new DrawArea(width, height, ((reach + PADDING_STEP) / PADDING_STEP) * PADDING_STEP);
    }

    /**
     * If nothing of a box can have an influence on the screen. All values are pixels of the screen.
     */
    boolean isOutside(double left, double top, double right, double bottom) {
        return (right <= -this.padding) || (bottom <= -this.padding) || (left >= (this.width + this.padding)) || (top >= (this.height + this.padding));
    }

    /**
     * If a mask is so large that only the visible part of it should be drawn.
     */
    boolean isTooLarge(double width, double height) {
        return (width * height) > Math.max(1L << 20, (long) this.width * this.height);
    }

}
