package de.keksuccino.persephone.rendering.blur;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which texels the passes of one blurred area read and write.
 *
 * <p>All areas share the same level textures, so everything outside of the regions that got written for the current area is garbage from other areas or older frames. Every region is exactly as much
 * bigger than the next one as the next pass reaches beyond its own texels. Making one of them smaller lets that garbage shine through at the edges of areas, making it bigger only costs time.</p>
 *
 * <p>Gets reused for every area, so it doesn't allocate anything.</p>
 */
final class BlurPlan {

    /** How many texels the B-spline of the composite pass reaches beyond the texel a pixel is in. */
    private static final int UPSAMPLE_REACH = 2;
    /** Half a pixel on every side is antialiased, the rest is for rounding. */
    private static final int ANTIALIASING_MARGIN = 1;

    private final Region composite = new Region();
    private final Region horizontal = new Region();
    private final Region vertical = new Region();
    private final Region[] downsample = new Region[BlurKernel.MAX_LEVELS + 1];
    private BlurKernel kernel = BlurKernel.NONE;

    BlurPlan() {
        for (int i = 0; i < this.downsample.length; i++) {
            this.downsample[i] = new Region();
        }
    }

    /**
     * Plans all passes for the area with the given center, which reaches by the given extents to each side. Everything about the area is in GUI units.
     *
     * @return false if nothing of the area is visible
     */
    boolean prepare(float centerX, float centerY, float extentX, float extentY, @Nullable ScreenRectangle scissor, @NotNull BlurKernel kernel, double guiScale, int targetWidth, int targetHeight) {
        this.kernel = kernel;
        this.composite.setToArea(centerX, centerY, extentX, extentY, guiScale, targetHeight).limit(targetWidth, targetHeight);
        if (scissor != null) this.composite.cutToScissor(scissor, guiScale, targetWidth, targetHeight);
        if (this.composite.isEmpty()) return false;
        if (!kernel.hasBlur()) return true;

        int level = kernel.level();
        int scale = kernel.levelScale();
        int levelWidth = levelSize(targetWidth, level);
        int levelHeight = levelSize(targetHeight, level);
        this.vertical.set(Math.floorDiv(this.composite.x0, scale), Math.floorDiv(this.composite.y0, scale), Math.ceilDiv(this.composite.x1, scale), Math.ceilDiv(this.composite.y1, scale)).grow(UPSAMPLE_REACH, UPSAMPLE_REACH).limit(levelWidth, levelHeight);
        // Two taps share one bilinear sample, which can read one texel more than the number of taps
        int gaussianReach = (kernel.taps() > 0) ? (kernel.taps() + 1) : 0;
        this.horizontal.set(this.vertical).grow(0, gaussianReach).limit(levelWidth, levelHeight);
        this.downsample[level].set(this.horizontal).grow(gaussianReach, 0).limit(levelWidth, levelHeight);
        for (int i = level - 1; i >= 1; i--) {
            // Every texel averages the 4x4 texels around its center
            Region next = this.downsample[i + 1];
            this.downsample[i].set(2 * next.x0, 2 * next.y0, 2 * next.x1, 2 * next.y1).grow(1, 1).limit(levelSize(targetWidth, i), levelSize(targetHeight, i));
        }
        return true;
    }

    @NotNull
    BlurKernel kernel() {
        return this.kernel;
    }

    /**
     * The pixels of the framebuffer that the area covers.
     */
    @NotNull
    Region composite() {
        return this.composite;
    }

    /**
     * What the horizontal pass of the Gaussian writes on the deepest level.
     */
    @NotNull
    Region horizontal() {
        return this.horizontal;
    }

    /**
     * What the vertical pass of the Gaussian writes on the deepest level, which is also what the composite pass reads.
     */
    @NotNull
    Region vertical() {
        return this.vertical;
    }

    /**
     * What gets sampled down to the level.
     */
    @NotNull
    Region downsample(int level) {
        return this.downsample[level];
    }

    /**
     * The size of a level along an axis of the framebuffer. If the size of the framebuffer can't get divided evenly, the last texel reaches beyond its edge.
     */
    static int levelSize(int targetSize, int level) {
        return Math.max(1, Math.ceilDiv(targetSize, 1 << level));
    }

    /**
     * A rectangle of texels. Its origin is at the bottom left, like for render passes, and {@code x1} and {@code y1} are the first texels that don't belong to it anymore.
     */
    static final class Region {

        private int x0;
        private int y0;
        private int x1;
        private int y1;

        @NotNull
        private Region set(int x0, int y0, int x1, int y1) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            return this;
        }

        @NotNull
        private Region set(@NotNull Region other) {
            return this.set(other.x0, other.y0, other.x1, other.y1);
        }

        /**
         * Casting to int limits numbers that are too big or not finite, so areas far outside of the screen end up empty instead of somewhere else.
         */
        @NotNull
        private Region setToArea(double centerX, double centerY, double extentX, double extentY, double guiScale, int targetHeight) {
            int left = (int)Math.floor(((centerX - extentX) * guiScale) - ANTIALIASING_MARGIN);
            int right = (int)Math.ceil(((centerX + extentX) * guiScale) + ANTIALIASING_MARGIN);
            int bottom = (int)Math.floor(targetHeight - ((centerY + extentY) * guiScale) - ANTIALIASING_MARGIN);
            int top = (int)Math.ceil(targetHeight - ((centerY - extentY) * guiScale) + ANTIALIASING_MARGIN);
            return this.set(left, bottom, right, top);
        }

        /**
         * Has to round exactly like the GUI renderer does for the scissor of everything else, otherwise the area is a pixel bigger or smaller than its surroundings.
         */
        private void cutToScissor(@NotNull ScreenRectangle scissor, double guiScale, int targetWidth, int targetHeight) {
            int left = (int)Math.max(0.0D, scissor.left() * guiScale);
            int right = (int)Math.min(targetWidth, scissor.right() * guiScale);
            int top = (int)Math.max(0.0D, scissor.top() * guiScale);
            int bottom = (int)Math.min(targetHeight, scissor.bottom() * guiScale);
            this.set(Math.max(this.x0, left), Math.max(this.y0, targetHeight - bottom), Math.min(this.x1, right), Math.min(this.y1, targetHeight - top));
        }

        @NotNull
        private Region grow(int horizontal, int vertical) {
            return this.set(this.x0 - horizontal, this.y0 - vertical, this.x1 + horizontal, this.y1 + vertical);
        }

        @NotNull
        private Region limit(int width, int height) {
            return this.set(Math.max(0, this.x0), Math.max(0, this.y0), Math.min(width, this.x1), Math.min(height, this.y1));
        }

        boolean isEmpty() {
            return (this.x1 <= this.x0) || (this.y1 <= this.y0);
        }

        int x() {
            return this.x0;
        }

        int y() {
            return this.y0;
        }

        int width() {
            return this.x1 - this.x0;
        }

        int height() {
            return this.y1 - this.y0;
        }

    }

}
