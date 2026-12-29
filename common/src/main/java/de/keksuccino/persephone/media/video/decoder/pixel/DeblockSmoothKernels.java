package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * Faster versions of the methods in {@link DeblockKernels} for the most common case: "smooth" pixels. All 8 pixels of a smooth piece get filtered, because they are clearly within all limits. Their
 * differences are small enough to calculate them with 8 pixels at once in lanes of 8 bits, so nothing has to get split into even and odd pixels. They are also not so dark or bright that the
 * filters would need a clamp.<br><br>
 *
 * Whether 8 pixels are smooth gets decided with halved pixels, because their differences fit into the lanes. Like in {@link DeblockKernels}, {@code limit + difference} and
 * {@code limit - difference} both have the highest bit of the lane exactly if the absolute difference isn't above the limit. The difference can still be so large that a lane overflows, which
 * also changes the lane next to it. But then the highest bit of the lane with the overflow is missing, so the pixels aren't smooth anyway.
 */
final class DeblockSmoothKernels {

    private static final long LANES = DeblockKernels.LANES;
    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;
    /** All bits of a lane except for the highest one. */
    private static final long HALVES = 0x7F7F7F7F7F7F7F7FL;

    /** The largest difference between neighbor rows on the same side of the edge. With a distance of 3 rows it's 123 at most then, so these differences fit into the lanes too. */
    static final int MAX_DIFFERENCE = 41;
    /** The largest |p0 - q0|. All filters can calculate such steps with lanes of 8 bits. */
    static final int MAX_STEP = 15;
    /** The largest 2 * |p0 - q0| + 2 * varianceLimit, see {@link #filterMacroblockEdge}. */
    static final int MAX_FILTER = 35;

    private DeblockSmoothKernels() {
    }

    /** If the pixels are smooth, for filters that only look at two rows on each side. */
    static boolean isSmooth(long p1, long p0, long q0, long q1, DeblockLimits limits) {
        long limit = limits.smoothLimit;
        long difference = ((p1 >>> 1) & HALVES) - ((p0 >>> 1) & HALVES);
        long lanes = (limit + difference) & (limit - difference);
        difference = ((q1 >>> 1) & HALVES) - ((q0 >>> 1) & HALVES);
        lanes &= (limit + difference) & (limit - difference);
        return (lanes & checkCenter(p0, q0, limits.smoothStepLimit) & LANES) == LANES;
    }

    /** If the pixels at the edge are smooth. Filters that look at more rows check that first, and {@link #areSidesSmooth} only if it's true. */
    static boolean isCenterSmooth(long p0, long q0, DeblockLimits limits) {
        return (checkCenter(p0, q0, limits.smoothStepLimit) & LANES) == LANES;
    }

    /** If the differences between neighbor rows on the same side of the edge are smooth, for filters that look at four rows on each side. */
    static boolean areSidesSmooth(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, DeblockLimits limits) {
        return (checkSides(p3, p2, p1, p0, q0, q1, q2, q3, limits.smoothLimit) & LANES) == LANES;
    }

    private static long checkCenter(long p0, long q0, long stepLimit) {
        p0 = (p0 >>> 1) & HALVES;
        q0 = (q0 >>> 1) & HALVES;
        long difference = p0 - q0;
        // The highest bit is set if both pixels are at least 16, and not set if both are below 240
        long notDark = (p0 + 0x7878787878787878L) & (q0 + 0x7878787878787878L);
        long bright = (p0 + 0x0808080808080808L) | (q0 + 0x0808080808080808L);
        return (stepLimit + difference) & (stepLimit - difference) & notDark & ~bright;
    }

    private static long checkSides(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, long limit) {
        p2 = (p2 >>> 1) & HALVES;
        p1 = (p1 >>> 1) & HALVES;
        q1 = (q1 >>> 1) & HALVES;
        q2 = (q2 >>> 1) & HALVES;
        long difference = p1 - ((p0 >>> 1) & HALVES);
        long lanes = (limit + difference) & (limit - difference);
        difference = p2 - p1;
        lanes &= (limit + difference) & (limit - difference);
        difference = ((p3 >>> 1) & HALVES) - p2;
        lanes &= (limit + difference) & (limit - difference);
        difference = q1 - ((q0 >>> 1) & HALVES);
        lanes &= (limit + difference) & (limit - difference);
        difference = q2 - q1;
        lanes &= (limit + difference) & (limit - difference);
        difference = ((q3 >>> 1) & HALVES) - q2;
        return lanes & (limit + difference) & (limit - difference);
    }

    /**
     * The narrow filter for smooth pixels.
     *
     * @param lanes The pixels to filter. All others keep their values.
     */
    static void filterNarrow(long[] rows, long p1, long p0, long q0, long q1, long lanes, DeblockLimits limits) {
        long mask = DeblockKernels.spread(lanes);
        long varianceMask = mask & ~findLowVariance(p1, p0, q0, q1, limits);
        long step = (q0 & mask) - (p0 & mask);
        long filter = step + (step << 1) + (p1 & varianceMask) - (q1 & varianceMask);
        // filter1 + 15, 15 - filter2 and Round2( filter1, 1 ) + 8 of DeblockKernels.filterNarrow. They are 0 to 30 here, so none of the clamps of the specification has an effect.
        long filter1 = ((0x7C7C7C7C7C7C7C7CL + filter) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter2 = ((0x7C7C7C7C7C7C7C7CL - filter) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter3 = ((filter1 + 0x0202020202020202L) >>> 1) & 0x1F1F1F1F1F1F1F1FL;
        // p0 and q0 change by 15 at most, so they stay inside of 0..255. p1 and q1 only change if they are close to them, and by about half of that.
        long change = (filter3 & ~varianceMask) - (0x0808080808080808L & ~varianceMask);
        rows[P0 - 1] = p1 + change;
        rows[P0] = p0 - filter2 + 0x0F0F0F0F0F0F0F0FL;
        rows[Q0] = q0 - filter1 + 0x0F0F0F0F0F0F0F0FL;
        rows[Q0 + 1] = q1 - change;
    }

    /**
     * The filter of VP8 for the edges between macroblocks (section 15.3 of RFC 6386) for smooth pixels, see {@link DeblockKernels#filterMacroblockEdge}.
     *
     * @return False if some pixels need a clamp. Nothing got written then.
     */
    static boolean filterMacroblockEdge(long[] rows, long p2, long p1, long p0, long q0, long q1, long q2, DeblockLimits limits) {
        long lowMask = findLowVariance(p1, p0, q0, q1, limits);
        // The filter value + 128. The ones of pixels with a high edge variance are only in "narrow", the others only in "wide" with + 37. All other lanes contain a filter value of 0.
        long step = q0 - p0;
        long filter = LANES + step + (step << 1) + p1 - q1;
        long narrow = (filter & ~lowMask) | (LANES & lowMask);
        long wide = filter - narrow + 0x2525252525252525L;
        long filter1 = ((narrow + 0x0404040404040404L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter2 = ((narrow + 0x0303030303030303L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        // Without a high edge variance, the filter value is 2 * (q0 - p0) + (p1 - p0) - (q1 - q0), so it's -35 to 35. In this range, the values that get subtracted here are exactly
        // ((27 * value + 63) >> 7) + 8, ((18 * value + 63) >> 7) + 6 and ((9 * value + 63) >> 7) + 3. They use that (9 * x + n) >> 7 is the same as (x + ((x + n) >> 3)) >> 4. change0 has another
        // 16 for filter1 and filter2.
        long wide3 = wide + (wide << 1);
        long change0 = 0x1818181818181818L - (((wide3 + ((wide3 >>> 3) & 0x1F1F1F1F1F1F1F1FL) + 0x0B0B0B0B0B0B0B0BL) >>> 4) & 0x0F0F0F0F0F0F0F0FL);
        long sum = wide + (((wide + 0x0202020202020202L) >>> 3) & 0x1F1F1F1F1F1F1F1FL);
        long change1 = 0x0606060606060606L - (((sum + 0x0A0A0A0A0A0A0A0AL) >>> 3) & 0x1F1F1F1F1F1F1F1FL);
        long change2 = 0x0303030303030303L - (((sum + 0x0E0E0E0E0E0E0E0EL) >>> 4) & 0x0F0F0F0F0F0F0F0FL);
        // Like in filterNarrow, p1 to q1 stay inside of 0..255
        long newP2 = p2 - change2;
        long newQ2 = q2 + change2;
        if (((DeblockKernels.wrapped(p2, newP2) | DeblockKernels.wrapped(q2, newQ2)) & LANES) != 0L) return false;
        rows[P0 - 2] = newP2;
        rows[P0 - 1] = p1 - change1;
        rows[P0] = p0 + filter2 - change0;
        rows[Q0] = q0 - filter1 + change0;
        rows[Q0 + 1] = q1 + change1;
        rows[Q0 + 2] = newQ2;
        return true;
    }

    /** The smooth pixels without a high edge variance, with all bits of their lanes. */
    private static long findLowVariance(long p1, long p0, long q0, long q1, DeblockLimits limits) {
        long limit = limits.smoothVarianceLimit;
        long difference = p1 - p0;
        long lanes = (limit + difference) & (limit - difference);
        difference = q1 - q0;
        return DeblockKernels.spread(lanes & (limit + difference) & (limit - difference) & LANES);
    }

    /**
     * The flat mask process: the pixels whose rows p1 to p3 and q1 to q3 differ from p0 and q0 by 1 at most.
     *
     * @return If only the center is smooth, but not the sides, the result is only valid if it contains all pixels. The reason is the same as for {@link #isSmooth}: a lane with a large difference
     * destroys the next one, but isn't in the result itself. A difference of 255 would be, but p0 and q0 are too far away from 0 and 255 for that.
     */
    static long findFlat(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long high = 0x8181818181818181L + p0;
        long low = 0x8181818181818181L - p0;
        long lanes = (high - p1) & (low + p1) & (high - p2) & (low + p2) & (high - p3) & (low + p3);
        high = 0x8181818181818181L + q0;
        low = 0x8181818181818181L - q0;
        return lanes & (high - q1) & (low + q1) & (high - q2) & (low + q2) & (high - q3) & (low + q3) & LANES;
    }

    /** If the outer rows of all pixels differ from p0 and q0 by 1 at most, see {@link DeblockWideFilters#findOuterFlat}. Only the center has to be smooth. */
    static boolean isOuterFlat(long[] rows, int size) {
        long p6 = rows[P0 - 6];
        long q6 = rows[Q0 + 6];
        // The filter with a size of 14 has no p7 and q7
        long p7 = (size == 14) ? p6 : rows[P0 - 7];
        long q7 = (size == 14) ? q6 : rows[Q0 + 7];
        long lanes = findFlat(p6, rows[P0 - 5], rows[P0 - 4], rows[P0], rows[Q0], rows[Q0 + 4], rows[Q0 + 5], q6);
        return (lanes & findFlat(p7, p7, p7, rows[P0], rows[Q0], q7, q7, q7)) == LANES;
    }

}
