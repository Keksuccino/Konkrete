package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.raster.Blur;
import org.jetbrains.annotations.NotNull;

/**
 * What happens to the masks of a segment after its glyphs got combined: blurs, the shadow, and which parts get removed because something else covers them. All values are rounded, so slightly different ones can share their masks.
 */
final class SegmentFilter {

    /** The largest error of a blur that's allowed, as a part of the full brightness. */
    private static final double BLUR_PRECISION = 1.0 / 256.0;
    /** How exact the radius of very small blurs is, in pixels. */
    private static final double RADIUS_PRECISION = 8.0 / 64.0;

    /** If the border is a box behind every glyph (border style 3). */
    boolean box;
    boolean hasBorder;
    boolean hasShadow;
    /**
     * If the border also covers the area below the text. That's the case for boxes, and for opaque text, where nobody can see it. Transparent text gets cut out of the border, because the border would
     * shine through and make it too dark.
     */
    boolean fillsBorder;
    /** If the shadow also covers the area below the text. It doesn't if the text is invisible, so only its border has a shadow then. */
    boolean fillsShadow;
    /** How often the small blur of {@code \be} gets applied. */
    int edgeBlur;
    /**
     * Strength of the gaussian blur as a number of steps, 0 for none. The steps get larger for strong blurs, because small differences are invisible there. {@link #getDeviationX()} turns them into
     * pixels.
     */
    int blurX;
    int blurY;
    /** Distance of the shadow in 1/64 pixels. */
    int shadowX;
    int shadowY;

    /**
     * Sets everything for a segment.
     *
     * @param run The one of its first visible glyph.
     * @param karaokeHides If the kind of karaoke draws the text or the border partly or not at all.
     */
    void set(@NotNull TextRun run, boolean karaokeHides, @NotNull EventScale scale) {
        TextStyle style = run.style;
        this.box = style.borderStyle == 3;
        this.hasBorder = (style.borderX != 0.0) || (style.borderY != 0.0);
        this.hasShadow = (style.shadowX != 0.0) || (style.shadowY != 0.0);
        this.fillsShadow = this.hasShadow && (karaokeHides || ((style.primaryColor >>> 24) != 0xFF) || this.box);
        // The shadow of invisible text without a border is invisible too
        if (!this.hasBorder && !this.fillsShadow) this.hasShadow = false;
        boolean opaque = ((style.primaryColor >>> 24) == 0) && ((style.secondaryColor >>> 24) == 0) && (run.fade == 0);
        this.fillsBorder = this.box || (this.hasBorder && opaque);
        this.edgeBlur = style.edgeBlur;
        double deviationX = style.blur * scale.layoutX() * Blur.DEVIATION_PER_BLUR;
        double deviationY = style.blur * scale.layoutY() * Blur.DEVIATION_PER_BLUR;
        this.blurX = roundBlur(deviationX);
        this.blurY = roundBlur(deviationY);
        this.shadowX = this.hasShadow ? roundShadow(style.shadowX * scale.borderX(), deviationX) : 0;
        this.shadowY = this.hasShadow ? roundShadow(style.shadowY * scale.borderY(), deviationY) : 0;
    }

    /**
     * The step size grows together with the deviation, so the steps are on a logarithmic scale.
     */
    private static int roundBlur(double deviation) {
        return (int) Math.rint(Math.log1p(deviation * (BLUR_PRECISION / RADIUS_PRECISION)) / BLUR_PRECISION);
    }

    private static double restoreBlur(int steps) {
        return Math.expm1(steps * BLUR_PRECISION) / (BLUR_PRECISION / RADIUS_PRECISION);
    }

    /**
     * The softer the shadow is, the less exact its position has to be.
     */
    private static int roundShadow(double distance, double deviation) {
        double step = (1.0 + (deviation * (BLUR_PRECISION / RADIUS_PRECISION))) * (RADIUS_PRECISION * 64.0);
        // The next lower power of 2
        int mask = (1 << Math.getExponent(step)) - 1;
        return ((int) Math.rint(distance * 64.0) + (mask >> 1)) & ~mask;
    }

    /**
     * The standard deviation of the gaussian blur in pixels, calculated from {@link #blurX}.
     */
    double getDeviationX() {
        return restoreBlur(this.blurX);
    }

    double getDeviationY() {
        return restoreBlur(this.blurY);
    }

    boolean hasBlur() {
        return (this.blurX != 0) || (this.blurY != 0) || (this.edgeBlur != 0);
    }

    /**
     * How many pixels outside of the screen can have an influence on what is visible.
     */
    int getReach() {
        int blur = Math.max(Blur.getPadding(this.getDeviationX()), Blur.getPadding(this.getDeviationY()));
        return blur + this.edgeBlur + (Math.max(Math.abs(this.shadowX), Math.abs(this.shadowY)) / 64) + 2;
    }

    void copyFrom(@NotNull SegmentFilter other) {
        this.box = other.box;
        this.hasBorder = other.hasBorder;
        this.hasShadow = other.hasShadow;
        this.fillsBorder = other.fillsBorder;
        this.fillsShadow = other.fillsShadow;
        this.edgeBlur = other.edgeBlur;
        this.blurX = other.blurX;
        this.blurY = other.blurY;
        this.shadowX = other.shadowX;
        this.shadowY = other.shadowY;
    }

    boolean isSame(@NotNull SegmentFilter other) {
        return (this.box == other.box) && (this.hasBorder == other.hasBorder) && (this.hasShadow == other.hasShadow) && (this.fillsBorder == other.fillsBorder) && (this.fillsShadow == other.fillsShadow) && (this.edgeBlur == other.edgeBlur) && (this.blurX == other.blurX) && (this.blurY == other.blurY) && (this.shadowX == other.shadowX) && (this.shadowY == other.shadowY);
    }

    int hash() {
        int hash = (this.box ? 1 : 0) | (this.hasBorder ? 2 : 0) | (this.hasShadow ? 4 : 0) | (this.fillsBorder ? 8 : 0) | (this.fillsShadow ? 16 : 0);
        hash = (hash * 31) + this.edgeBlur;
        hash = (hash * 31) + this.blurX;
        hash = (hash * 31) + this.blurY;
        hash = (hash * 31) + this.shadowX;
        return (hash * 31) + this.shadowY;
    }

}
