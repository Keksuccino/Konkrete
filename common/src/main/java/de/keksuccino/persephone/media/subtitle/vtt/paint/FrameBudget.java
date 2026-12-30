package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.MaskBudget;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import org.jetbrains.annotations.NotNull;

/**
 * Limits what a single frame can need: memory for masks, and time for drawing. Normal subtitles never get close to it. But a style sheet needs only one line to put a gradient with thousands of rectangles behind every word, or dozens of shadows
 * as large as the screen behind thousands of cues. Gradients get left out first, and cues that don't fit anymore stay invisible.
 */
public final class FrameBudget {

    /** Memory for the masks of everything that's visible at the same time, in bytes. */
    private static final long MASK_MEMORY = 256L << 20;
    /** How many pixels can get drawn. That's 250 times everything on a 4K screen, and takes about a second. */
    private static final long MAX_COST = 1L << 31;
    /** Every single thing needs memory and has to get sorted, no matter how small it is. That takes as long as this many pixels. It's also what limits the number of things, to about 500 thousand. */
    private static final long STEP_COST = 4096L;
    /** The same for every row of a thing. */
    private static final long ROW_COST = 64L;

    private final MaskBudget masks = new MaskBudget(MASK_MEMORY);
    private int width;
    private int height;
    private long cost;

    /**
     * @param width The size of the canvas in pixels. Nothing outside of it gets drawn.
     */
    void setCanvas(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /**
     * Starts counting from the beginning. All visible pictures have to get counted again after that, see {@link CuePicture#count()}.
     */
    public void nextFrame() {
        this.masks.nextFrame();
        this.cost = 0L;
    }

    /**
     * What drawing something with this size costs, no matter how much of it is on the canvas.
     */
    long getCost(int width, int height) {
        return STEP_COST + (Math.max(0L, Math.min(height, this.height)) * (Math.max(0L, Math.min(width, this.width)) + ROW_COST));
    }

    /**
     * Counts the masks of a segment. Several pictures can share them, then they only count once.
     *
     * @return False if there isn't enough memory for them anymore. Then they must not be kept.
     */
    boolean accept(@NotNull SegmentMasks masks) {
        return this.masks.accept(masks);
    }

    /**
     * @return False if there isn't enough time for it anymore.
     */
    boolean accept(long cost) {
        if (cost > (MAX_COST - this.cost)) return false;
        this.cost += cost;
        return true;
    }

    /**
     * If something that nobody needs can get drawn, so there still is enough time for everything else. Doesn't count it.
     */
    boolean isAffordable(long cost) {
        return cost <= ((MAX_COST - this.cost) / 2L);
    }

    /**
     * Gives back what got counted before, because it doesn't get drawn after all.
     */
    void release(long cost) {
        this.cost -= cost;
    }

}
