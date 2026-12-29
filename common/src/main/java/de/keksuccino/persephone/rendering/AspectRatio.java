package de.keksuccino.persephone.rendering;

/**
 * The proportions of an image, or of anything else that has a size. Calculates how big the image has to be to fill an area without getting stretched.
 *
 * <p>The size of the image goes into the constructor, and the size of the area goes into {@link #fit(int, int)} or {@link #cover(int, int)}:</p>
 *
 * <pre>{@code
 * AspectRatio.Size size = new AspectRatio(imageWidth, imageHeight).fit(areaWidth, areaHeight);
 * }</pre>
 *
 * <p>For textures, {@link de.keksuccino.persephone.rendering.texture.RenderableTexture#getAspectRatio()} returns the ratio with the size of the texture.</p>
 *
 * <p>Decimals of the results get cut off, so the short side of a very thin image can end up as 0. If the width or height of the image is 0, for example because it isn't loaded yet,
 * at least one side of every {@link Size} is 0 too.</p>
 *
 * @param width the width of the image
 * @param height the height of the image
 */
public record AspectRatio(int width, int height) {

    /**
     * @return The width the image needs to keep its proportions when it gets drawn with the given height.
     */
    public int getWidthFor(int height) {
        return scale(height, this.width, this.height);
    }

    /**
     * @return The height the image needs to keep its proportions when it gets drawn with the given width.
     */
    public int getHeightFor(int width) {
        return scale(width, this.height, this.width);
    }

    /**
     * Makes the image just big enough to cover the whole area. There is never empty space, but the image can be bigger than the area in one direction,
     * so the part outside the area has to get cut off when drawing it.
     *
     * <p>For example, a 1920x1080 image has to be 533x300 to cover an area of 300x300. Images that are smaller than the area get scaled up.</p>
     *
     * @param areaWidth the width of the area the image should cover
     * @param areaHeight the height of the area the image should cover
     * @return The size to draw the image with.
     */
    public Size cover(int areaWidth, int areaHeight) {
        int coverWidth = this.getWidthFor(areaHeight);
        return (coverWidth < areaWidth) ? new Size(areaWidth, this.getHeightFor(areaWidth)) : new Size(coverWidth, areaHeight);
    }

    /**
     * Makes the image as big as possible while it still fits into the area. The whole image is visible, but it can be smaller than the area in one direction,
     * which leaves empty space there.
     *
     * <p>For example, a 1920x1080 image has to be 300x168 to fit into an area of 300x300. Images that are smaller than the area get scaled up.</p>
     *
     * @param areaWidth the width of the area the image should fit into
     * @param areaHeight the height of the area the image should fit into
     * @return The size to draw the image with.
     */
    public Size fit(int areaWidth, int areaHeight) {
        int fitWidth = this.getWidthFor(areaHeight);
        return (fitWidth > areaWidth) ? new Size(areaWidth, this.getHeightFor(areaWidth)) : new Size(fitWidth, areaHeight);
    }

    // Has to multiply first and only use whole numbers. A ratio with decimals isn't exact, so 49 * (1 / 49.0) is slightly less than 1, which would get cut off to 0.
    private static int scale(int length, int multiplier, int divisor) {
        return (divisor == 0) ? 0 : (int)((long)length * multiplier / divisor);
    }

    public record Size(int width, int height) {
    }

}
