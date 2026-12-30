package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

/**
 * The limits that decide which pixels of an edge get filtered, and how. All of them are longs with the same value in every lane, except for {@link #combine combined} ones.
 */
public final class DeblockLimits {

    /** A 1 in every lane with 16 bits. */
    private static final long ONES_16 = 0x0001000100010001L;
    /** A 1 in every lane with 8 bits. */
    private static final long ONES_8 = 0x0101010101010101L;
    private static final int LEVELS = 64;
    /** With {@link #getIndex} as index. */
    private static final DeblockLimits[] TABLE = new DeblockLimits[8 * LEVELS];

    static {
        for (int sharpness = 0; sharpness < 8; sharpness++) {
            for (int level = 0; level < LEVELS; level++) {
                int limit = getLimit(sharpness, level);
                // Level 0 never filters anything
                TABLE[getIndex(sharpness, level)] = (level == 0) ? new DeblockLimits() : new DeblockLimits(limit, (2 * (level + 2)) + limit, level >> 4);
            }
        }
    }

    // For DeblockKernels. The values are DeblockKernels.PASS + limit in lanes with 16 bits.
    /** The limit of the differences between neighbor rows (limit). */
    long limit;
    /** The limit of 4 * |p0 - q0| + |p1 - q1|. That's the same as comparing |p0 - q0| * 2 + |p1 - q1| / 2 with blimit if it's 2 * blimit + 1. */
    long edgeLimit;
    /** The limit above which a pixel has a high edge variance (thresh). */
    long varianceLimit;

    // For DeblockSmoothKernels. The values are 128 + limit in lanes with 8 bits.
    /** The limit of the differences between halved neighbor rows on the same side of the edge. */
    long smoothLimit;
    /** The limit of the difference between the halved p0 and q0. */
    long smoothStepLimit;
    /** The same as {@link #varianceLimit}. */
    long smoothVarianceLimit;
    /** If neighbor rows of flat pixels are always within the limit. They differ by 2 at most. */
    boolean allowsFlat;

    /**
     * Limits that no pixel is within, so nothing gets filtered.
     */
    public DeblockLimits() {
        // So far below PASS that no difference of pixels can reach it
        this.edgeLimit = (DeblockKernels.PASS - 0x1000) * ONES_16;
        // These two don't matter for pixels outside of the edge limit. But they must not be 0, because then the lanes could get negative and borrow from the lanes of other pixels.
        this.limit = DeblockKernels.PASS * ONES_16;
        this.varianceLimit = DeblockKernels.PASS * ONES_16;
    }

    /**
     * @param limit The limit of the differences between neighbor pixels on the same side of the edge, at least 1.
     * @param edgeLimit The limit of |p0 - q0| * 2 + |p1 - q1| / 2 (blimit).
     * @param varianceLimit The largest difference between neighbor pixels that isn't a high edge variance (thresh). With -1, all pixels have one.
     */
    public DeblockLimits(int limit, int edgeLimit, int varianceLimit) {
        this.limit = (DeblockKernels.PASS + limit) * ONES_16;
        this.edgeLimit = (DeblockKernels.PASS + (2 * edgeLimit) + 1) * ONES_16;
        this.varianceLimit = (DeblockKernels.PASS + varianceLimit) * ONES_16;
        this.allowsFlat = limit >= 2;
        // Pixels whose halves differ by n differ by 2 * n + 1 at most
        int smoothLimit = (Math.min(limit, DeblockSmoothKernels.MAX_DIFFERENCE) - 1) >> 1;
        // |p1 - q1| isn't above |p0 - q0| + 2 * difference
        int difference = (2 * smoothLimit) + 1;
        int step = (Math.min((2 * edgeLimit) + 1, DeblockKernels.MAX_NARROW) - (2 * difference)) / 5;
        step = Math.min(step, Math.min(DeblockSmoothKernels.MAX_STEP, (DeblockSmoothKernels.MAX_FILTER - (2 * varianceLimit)) >> 1));
        if (step <= 0) return;
        int smoothStep = (step - 1) >> 1;
        this.smoothLimit = (128 + smoothLimit) * ONES_8;
        this.smoothStepLimit = (128 + smoothStep) * ONES_8;
        this.smoothVarianceLimit = (128 + varianceLimit) * ONES_8;
    }

    /**
     * The limits of AV1 (section 7.14.4 of the specification) and VP9 (section 8.8).<br>
     * <b>Never call {@link #combine} on the result.</b> All threads and videos share these objects.
     *
     * @param index See {@link #getIndex}.
     */
    @NotNull
    public static DeblockLimits get(int index) {
        return TABLE[index];
    }

    /**
     * The levels of a sharpness value are neighbors, so {@code getIndex(sharpness, 0) + level} is the same.
     */
    public static int getIndex(int sharpness, int level) {
        return (sharpness * LEVELS) + level;
    }

    /**
     * The sharpness of an index from {@link #getIndex}.
     */
    public static int getSharpness(int index) {
        return index / LEVELS;
    }

    /**
     * The level of an index from {@link #getIndex}. With level 0, nothing gets filtered.
     */
    public static int getLevel(int index) {
        return index % LEVELS;
    }

    /**
     * The limit of the differences between neighbor pixels. All codecs calculate it the same way.
     */
    public static int getLimit(int sharpness, int level) {
        int limit = level >> ((sharpness > 4) ? 2 : ((sharpness > 0) ? 1 : 0));
        if (sharpness > 0) limit = Math.min(limit, 9 - sharpness);
        return Math.max(1, limit);
    }

    /**
     * Sets these limits to the ones of {@code first} for the first 4 pixels and the ones of {@code second} for the last 4 pixels. That's for pieces of 8 pixels whose halves have different levels,
     * which only AV1 has.<br>
     * This overwrites the object, so it needs one that was created with {@link #DeblockLimits()}, and every thread needs its own. With an object from {@link #get}, it would change the filters of all
     * videos until the game exits. The parameters only get read, so they can come from there.
     */
    public void combine(@NotNull DeblockLimits first, @NotNull DeblockLimits second) {
        this.limit = combine(first.limit, second.limit);
        this.edgeLimit = combine(first.edgeLimit, second.edgeLimit);
        this.varianceLimit = combine(first.varianceLimit, second.varianceLimit);
        this.smoothLimit = combine(first.smoothLimit, second.smoothLimit);
        this.smoothStepLimit = combine(first.smoothStepLimit, second.smoothStepLimit);
        this.smoothVarianceLimit = combine(first.smoothVarianceLimit, second.smoothVarianceLimit);
        this.allowsFlat = first.allowsFlat && second.allowsFlat;
    }

    private static long combine(long first, long second) {
        return (first & 0xFFFFFFFFL) | (second & 0xFFFFFFFF00000000L);
    }

}
