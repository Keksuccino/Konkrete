package de.keksuccino.persephone.rendering;

/**
 * Calculates sizes that keep the proportions of something, like an image. Decimals get cut off.
 *
 * @param width the original width
 * @param height the original height
 */
public record AspectRatio(int width, int height) {

    public int getWidthFor(int height) {
        return (this.height == 0) ? 0 : (int)(height * ((double)this.width / this.height));
    }

    public int getHeightFor(int width) {
        return (this.width == 0) ? 0 : (int)(width / ((double)this.width / this.height));
    }

    /**
     * The smallest size that covers the whole area, so it can be bigger than the area in one direction.
     */
    public Size cover(int areaWidth, int areaHeight) {
        int coverWidth = this.getWidthFor(areaHeight);
        return (coverWidth < areaWidth) ? new Size(areaWidth, this.getHeightFor(areaWidth)) : new Size(coverWidth, areaHeight);
    }

    /**
     * The biggest size that fits into the area, so it can be smaller than the area in one direction.
     */
    public Size fit(int areaWidth, int areaHeight) {
        int fitWidth = this.getWidthFor(areaHeight);
        return (fitWidth > areaWidth) ? new Size(areaWidth, this.getHeightFor(areaWidth)) : new Size(fitWidth, areaHeight);
    }

    public record Size(int width, int height) {
    }

}
