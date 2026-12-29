package de.keksuccino.persephone.rendering.blur;

import org.jetbrains.annotations.NotNull;

/**
 * How the blur reaches a radius: which level it gets sampled down to, and how strong the Gaussian on that level is.
 *
 * <p>Every level has half the resolution of the one above it and averages 4x4 of its texels. The deepest one gets a separable Gaussian, and the composite pass scales it up again with a cubic B-spline.
 * Each of these steps blurs by a known variance: 1.25 texels² of the source per downsample step, and 1/3 texels² of the deepest level for the B-spline. The Gaussian gets exactly the variance that is
 * left, so the blur gets stronger continuously with the radius, even where the number of levels changes.</p>
 *
 * @param level the deepest level, 1 has half the resolution of the framebuffer
 * @param sigma sigma of the Gaussian in texels of the deepest level, 0 if it needs no Gaussian
 * @param taps samples of the Gaussian per side
 * @param strength how much of the blur gets mixed over the sharp background, 0 if there is no blur at all
 */
record BlurKernel(int level, float sigma, int taps, float strength) {

    static final BlurKernel NONE = new BlurKernel(1, 0.0F, 0, 0.0F);

    /** Limits the work of the GPU, in pixels of the framebuffer. Bigger radii look the same as this one. */
    static final float MAX_FRAMEBUFFER_RADIUS = 170.0F;
    /** The biggest radius needs level 7. */
    static final int MAX_LEVELS = 8;
    /** The shader never does more than this, no matter what the uniforms say. */
    static final int MAX_TAPS = 24;

    private static final double DOWNSAMPLE_VARIANCE = 1.25D;
    private static final double UPSAMPLE_VARIANCE = 1.0D / 3.0D;
    private static final double MIN_GAUSSIAN_SIGMA = 0.05D;
    private static final double TAPS_PER_SIGMA = 3.0D;

    /**
     * Radii that need less blur than a single downsample step already adds mix that smallest blur with the sharp background, so the blur doesn't jump when a radius grows from 0.
     *
     * @param radius in GUI units
     */
    @NotNull
    static BlurKernel resolve(float radius, double guiScale) {
        // Written this way, it also catches NaN
        if (!(radius > 0.0F)) return NONE;
        double variance = targetVariance(Math.min(radius * guiScale, MAX_FRAMEBUFFER_RADIUS));
        int level = 1;
        // Goes one level deeper as long as its Gaussian still gets a sigma of at least one texel, because smaller ones make the texels of the level visible
        while ((level < MAX_LEVELS) && (variance >= (chainVariance(level + 1) + levelArea(level + 1)))) {
            level++;
        }
        double remainingVariance = (variance - chainVariance(level)) / levelArea(level);
        if (remainingVariance <= 0.0D) return new BlurKernel(level, 0.0F, 0, (float)(variance / chainVariance(level)));
        double sigma = Math.sqrt(remainingVariance);
        if (sigma < MIN_GAUSSIAN_SIGMA) return new BlurKernel(level, 0.0F, 0, 1.0F);
        int taps = (int)Math.min(MAX_TAPS, Math.ceil(sigma * TAPS_PER_SIGMA));
        return new BlurKernel(level, (float)sigma, taps, 1.0F);
    }

    /**
     * Defines how strong the blur of a radius looks, as variance in framebuffer pixels² per axis. It's the one of Minecraft's menu blur, so the same radius looks the same in both: {@code box_blur.fsh}
     * averages 2r+1 pixels, which has a variance of r(r+1)/3, and {@code post_effect/blur.json} does that three times in a row.
     */
    static double targetVariance(double framebufferRadius) {
        return framebufferRadius * (framebufferRadius + 1.0D);
    }

    /**
     * The variance in framebuffer pixels² per axis that sampling down to the level and back up again already adds.
     */
    static double chainVariance(int level) {
        double area = levelArea(level);
        return (DOWNSAMPLE_VARIANCE * (area - 1.0D) / 3.0D) + (UPSAMPLE_VARIANCE * area);
    }

    /**
     * How many framebuffer pixels one texel of the level covers.
     */
    static double levelArea(int level) {
        return 1L << (2 * level);
    }

    boolean hasBlur() {
        return this.strength > 0.0F;
    }

    /**
     * How many framebuffer pixels one texel of the deepest level covers per axis.
     */
    int levelScale() {
        return 1 << this.level;
    }

}
