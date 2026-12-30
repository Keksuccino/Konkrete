package de.keksuccino.persephone.media.subtitle.glyph;

/**
 * The area where a mask can have something visible: the screen itself, and around it as far as blurs and shadows can reach, or as far as a collision can move the event. Masks that are larger than
 * the screen only get drawn inside of this area, which saves a lot of memory. Smaller masks ignore it and always get drawn completely, so they can get used at every position.
 *
 * @param padding How far the area reaches over the edges of the screen.
 */
public record DrawArea(int width, int height, int padding) {

    private static final int PADDING_STEP = 64;

    /**
     * Makes the area for a screen. Its padding gets rounded up to a multiple of {@link #PADDING_STEP}, because the area is a part of the keys in the caches. Otherwise, a blur that grows a bit in
     * every frame would need new masks every time.
     *
     * @param reach How many pixels outside of the screen can have an influence on it.
     */
    public static DrawArea of(int width, int height, int reach) {
        return new DrawArea(width, height, ((reach + PADDING_STEP) / PADDING_STEP) * PADDING_STEP);
    }

    /**
     * If nothing of a box can have an influence on the screen. All values are pixels of the screen.
     */
    public boolean isOutside(double left, double top, double right, double bottom) {
        return (right <= -this.padding) || (bottom <= -this.padding) || (left >= (this.width + this.padding)) || (top >= (this.height + this.padding));
    }

    /**
     * If a mask is so large that only the visible part of it should be drawn.
     */
    public boolean isTooLarge(double width, double height) {
        return (width * height) > Math.max(1L << 20, (long) this.width * this.height);
    }

}
