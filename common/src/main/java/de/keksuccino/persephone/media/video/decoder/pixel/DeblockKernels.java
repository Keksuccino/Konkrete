package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * Decides which of 8 neighbor pixels along an edge get filtered, and applies the narrow filters. AV1 (section 7.14.6 of the specification), VP9 (section 8.8) and VP8 (section 15 of RFC 6386) have
 * nearly the same filters. The section numbers below are the ones of AV1. It works with the rows of pixels on both sides of a horizontal edge, {@link DeblockRows} and {@link DeblockColumns} load and
 * store them.<br><br>
 *
 * Every row of 8 pixels is one long with 8 bits per pixel ("lane"). The names of the rows are the ones of the specifications: p0 is the row above the edge, p1 the one above p0, q0 the row below the
 * edge and so on. The filters read and write them in an array with the rows p7 to p0 and q0 to q7, {@link #P0} and {@link #Q0} are the indexes of the two rows at the edge. Sets of pixels are longs
 * too, and have the highest bit of the lane of every pixel in the set ({@link #LANES}).<br><br>
 *
 * <b>Measuring:</b> Differences of pixels need 9 bits, so every row gets split into its even and its odd pixels with 16 bits per lane. Limits are lanes with {@link #PASS} + limit, see
 * {@link DeblockLimits}. {@code limit + difference} and {@code limit - difference} both have the PASS bit exactly if the absolute difference isn't above the limit. The lanes of a difference can be
 * negative and then borrow from the next lane, but that's fine as long as the final sum of every lane isn't negative.<br><br>
 *
 * <b>Filtering:</b> The changes of the pixels get calculated with lanes of 8 bits. Every value in front of a shift has to be 0 to 255 in all lanes, otherwise it destroys the lanes next to it. That's
 * why they have a bias, and why it only works if the step between p0 and q0 isn't too large. The few pixels with a larger step get filtered by {@link DeblockScalarFilter}. Pixels that don't get
 * filtered have a step of 0 in the meantime.
 */
final class DeblockKernels {

    static final long LANES = 0x8080808080808080L;
    /** Number of rows in the arrays of the filters. */
    static final int ROWS = 16;
    static final int P0 = 7;
    static final int Q0 = 8;

    /** The bit of a limit that is still there after adding or subtracting a difference that isn't above the limit. */
    static final int PASS = 0x4000;
    private static final long PASS_LANES = 0x4000400040004000L;
    private static final long EVEN = 0x00FF00FF00FF00FFL;
    private static final long FLAT_LIMIT = PASS_LANES | 0x0001000100010001L;
    /** The results of the measure methods contain the set of pixels to filter, and the flat ones of them shifted to the right by this value. */
    private static final int FLAT_SHIFT = 1;

    /** The largest 4 * |p0 - q0| + |p1 - q1| that the narrow filter can calculate with lanes of 8 bits. */
    static final int MAX_NARROW = 123;

    private DeblockKernels() {
    }

    /**
     * The filter mask process (section 7.14.6.2) for edges with a filter size of 4.
     *
     * @return The set of pixels to filter.
     */
    static long measure4(long p1, long p0, long q0, long q1, DeblockLimits limits) {
        return checkEdge(p1, p0, q0, q1, limits.limit, limits.edgeLimit);
    }

    /**
     * The filter mask process and the flat mask process for filters that look at p3 to q3. Intentionally not split into smaller methods, see {@link DeblockPiece#filter}. The branches between the
     * checks have the same purpose: every check only needs a few values.
     *
     * @param findFlat If the flat pixels are needed.
     * @return The set of pixels to filter, and the flat ones of them (see {@link #getFlat}).
     */
    static long measure8(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, DeblockLimits limits, boolean findFlat) {
        long limit = limits.limit;
        long edgeLimit = limits.edgeLimit;
        long lanes = checkEdge(p1, p0, q0, q1, limit, edgeLimit);
        if (lanes == 0L) return 0L;
        long flat = 0L;
        if (findFlat) {
            flat = lanes & checkFlat(p3, p2, p1, p0);
            if (flat != 0L) flat &= checkFlat(q3, q2, q1, q0);
            // Neighbor rows of flat pixels differ by 2 at most, so the other limits can't matter if all of them allow that
            if ((flat == lanes) && (((limit - 0x0002000200020002L) & PASS_LANES) == PASS_LANES)) return lanes | (flat >>> FLAT_SHIFT);
        }
        long even = within((p3 & EVEN) - (p2 & EVEN), limit) & within((p2 & EVEN) - (p1 & EVEN), limit);
        long odd = within(((p3 >>> 8) & EVEN) - ((p2 >>> 8) & EVEN), limit) & within(((p2 >>> 8) & EVEN) - ((p1 >>> 8) & EVEN), limit);
        lanes &= merge(even, odd);
        if (lanes == 0L) return 0L;
        even = within((q3 & EVEN) - (q2 & EVEN), limit) & within((q2 & EVEN) - (q1 & EVEN), limit);
        odd = within(((q3 >>> 8) & EVEN) - ((q2 >>> 8) & EVEN), limit) & within(((q2 >>> 8) & EVEN) - ((q1 >>> 8) & EVEN), limit);
        lanes &= merge(even, odd);
        return lanes | ((flat & lanes) >>> FLAT_SHIFT);
    }

    /** The flat pixels in the result of {@link #measure8}. */
    static long getFlat(long measured) {
        return (measured << FLAT_SHIFT) & LANES;
    }

    /** The part of filterMask (section 7.14.6.2) that all filter sizes need. */
    private static long checkEdge(long p1, long p0, long q0, long q1, long limit, long edgeLimit) {
        long even = checkEdgeLanes(p1 & EVEN, p0 & EVEN, q0 & EVEN, q1 & EVEN, limit, edgeLimit);
        long odd = checkEdgeLanes((p1 >>> 8) & EVEN, (p0 >>> 8) & EVEN, (q0 >>> 8) & EVEN, (q1 >>> 8) & EVEN, limit, edgeLimit);
        return merge(even, odd);
    }

    private static long checkEdgeLanes(long p1, long p0, long q0, long q1, long limit, long edgeLimit) {
        long step = (p0 - q0) << 2;
        long outerStep = p1 - q1;
        return within(step + outerStep, edgeLimit) & within(step - outerStep, edgeLimit) & within(p1 - p0, limit) & within(q1 - q0, limit);
    }

    /** One side of flatMask and flatMask2 (section 7.14.6.2): the pixels of three rows that differ from the reference row by 1 at most. */
    private static long checkFlat(long row0, long row1, long row2, long reference) {
        long even = checkFlatLanes(row0 & EVEN, row1 & EVEN, row2 & EVEN, reference & EVEN);
        long odd = checkFlatLanes((row0 >>> 8) & EVEN, (row1 >>> 8) & EVEN, (row2 >>> 8) & EVEN, (reference >>> 8) & EVEN);
        return merge(even, odd);
    }

    /** The same for four rows. */
    static long checkFlat(long row0, long row1, long row2, long row3, long reference) {
        long even = checkFlatLanes(row0 & EVEN, row1 & EVEN, row2 & EVEN, reference & EVEN) & within((row3 & EVEN) - (reference & EVEN), FLAT_LIMIT);
        long odd = checkFlatLanes((row0 >>> 8) & EVEN, (row1 >>> 8) & EVEN, (row2 >>> 8) & EVEN, (reference >>> 8) & EVEN) & within(((row3 >>> 8) & EVEN) - ((reference >>> 8) & EVEN), FLAT_LIMIT);
        return merge(even, odd);
    }

    private static long checkFlatLanes(long row0, long row1, long row2, long reference) {
        long high = FLAT_LIMIT + reference;
        long low = FLAT_LIMIT - reference;
        return (high - row0) & (low + row0) & (high - row1) & (low + row1) & (high - row2) & (low + row2);
    }

    /** hevMask (section 7.14.6.2) of the given pixels. */
    private static long findHighVariance(long p1, long p0, long q0, long q1, long varianceLimit, long lanes) {
        long even = within((p1 & EVEN) - (p0 & EVEN), varianceLimit) & within((q1 & EVEN) - (q0 & EVEN), varianceLimit);
        long odd = within(((p1 >>> 8) & EVEN) - ((p0 >>> 8) & EVEN), varianceLimit) & within(((q1 >>> 8) & EVEN) - ((q0 >>> 8) & EVEN), varianceLimit);
        return lanes & ~merge(even, odd);
    }

    private static long within(long difference, long limit) {
        return (limit + difference) & (limit - difference);
    }

    /** The pixels whose |p0 - q0| isn't above the given one. */
    static long checkStep(long p0, long q0, int maxStep) {
        long limit = PASS_LANES + (maxStep * 0x0001000100010001L);
        return merge(within((p0 & EVEN) - (q0 & EVEN), limit), within(((p0 >>> 8) & EVEN) - ((q0 >>> 8) & EVEN), limit));
    }

    /** Combines the PASS bits of the even and the odd pixels to a set of pixels. */
    private static long merge(long even, long odd) {
        return ((even & PASS_LANES) >>> 7) | ((odd & PASS_LANES) << 1);
    }

    /** Turns a set of pixels into a mask with all bits of their lanes. */
    static long spread(long lanes) {
        return (lanes << 1) - (lanes >>> 7);
    }

    /** If {@code edgeLimit} allows a value of 4 * |p0 - q0| + |p1 - q1| above {@code value} for any pixel. Works for values from 1 to 511. */
    private static boolean allowsAbove(long edgeLimit, int value) {
        return ((edgeLimit + ((511 - value) * 0x0001000100010001L)) & 0x0200020002000200L) != 0L;
    }

    /**
     * The narrow filter process (section 7.14.6.3). Writes the rows p1 to q1 and only reads the parameters, so the array doesn't need to have these rows already.
     *
     * @param lanes The pixels to filter. All others keep their values.
     */
    static void filterNarrow(long[] rows, long p1, long p0, long q0, long q1, long lanes, DeblockLimits limits) {
        // The pixels whose step is small enough for lanes of 8 bits. The limit of neighbor rows is one that all differences pass.
        long small = lanes;
        if (allowsAbove(limits.edgeLimit, MAX_NARROW)) small &= checkEdge(p1, p0, q0, q1, PASS_LANES | EVEN, PASS_LANES + (MAX_NARROW * 0x0001000100010001L));
        long variance = findHighVariance(p1, p0, q0, q1, limits.varianceLimit, lanes);
        long mask = spread(small);
        long varianceMask = spread(variance & small);
        // filter + 128, which is 5 to 251 here, so none of the clamps of the specification has an effect. It's 128 for pixels that don't get filtered, so they don't change.
        long step = (q0 & mask) - (p0 & mask);
        long filter = LANES + step + (step << 1) + ((p1 & varianceMask) - (q1 & varianceMask));
        // filter1 + 16, filter2 + 16 and Round2( filter1, 1 ) + 8
        long filter1 = ((filter + 0x0404040404040404L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter2 = ((filter + 0x0303030303030303L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter3 = ((filter1 + 0x0101010101010101L) >>> 1) & 0x1F1F1F1F1F1F1F1FL;
        // Pixels with a high edge variance keep p1 and q1
        long change = (filter3 & ~varianceMask) - (0x0808080808080808L & ~varianceMask);
        long newP1 = p1 + change;
        long newP0 = p0 + filter2 - 0x1010101010101010L;
        long newQ0 = q0 - filter1 + 0x1010101010101010L;
        long newQ1 = q1 - change;
        if (((wrapped(p1, newP1) | wrapped(p0, newP0) | wrapped(q0, newQ0) | wrapped(q1, newQ1)) & LANES) != 0L) {
            // Very dark and very bright pixels need the clamp to 0..255
            newP1 = p1;
            newP0 = p0;
            newQ0 = q0;
            newQ1 = q1;
            small = 0L;
        }
        rows[P0 - 1] = newP1;
        rows[P0] = newP0;
        rows[Q0] = newQ0;
        rows[Q0 + 1] = newQ1;
        if (small != lanes) DeblockScalarFilter.filterNarrow(rows, lanes ^ small, variance);
    }

    /**
     * The filter of VP8 for the edges between macroblocks (section 15.3 of RFC 6386). Pixels with a high edge variance get the narrow filter, all others change by 27/128, 18/128 and 9/128 of the
     * filter value. Writes the rows p2 to q2 and only reads the parameters.
     *
     * @param lanes The pixels to filter. All others keep their values.
     */
    static void filterMacroblockEdge(long[] rows, long p2, long p1, long p0, long q0, long q1, long q2, long lanes, DeblockLimits limits) {
        long small = lanes;
        if (allowsAbove(limits.edgeLimit, MAX_NARROW)) small &= checkEdge(p1, p0, q0, q1, PASS_LANES | EVEN, PASS_LANES + (MAX_NARROW * 0x0001000100010001L));
        long variance = findHighVariance(p1, p0, q0, q1, limits.varianceLimit, lanes);
        if (!filterMacroblockEdge(rows, p2, p1, p0, q0, q1, q2, spread(small), spread(variance & small))) {
            rows[P0 - 2] = p2;
            rows[P0 - 1] = p1;
            rows[P0] = p0;
            rows[Q0] = q0;
            rows[Q0 + 1] = q1;
            rows[Q0 + 2] = q2;
            small = 0L;
        }
        if (small != lanes) DeblockScalarFilter.filterMacroblockEdge(rows, lanes ^ small, variance);
    }

    /**
     * Filters pixels whose step is small enough for lanes of 8 bits.
     *
     * @param mask The pixels to filter, with all bits of their lanes.
     * @param varianceMask The ones of them with a high edge variance.
     * @return False if some pixels are so dark or bright that they need a clamp. Nothing got written then.
     */
    static boolean filterMacroblockEdge(long[] rows, long p2, long p1, long p0, long q0, long q1, long q2, long mask, long varianceMask) {
        // The filter value + 128, see filterNarrow. Both kinds of pixels get 128 in the part of the other kind, which changes nothing.
        long step = (q0 & mask) - (p0 & mask);
        long filter = LANES + step + (step << 1) + (p1 & mask) - (q1 & mask);
        long narrow = (filter & varianceMask) | (LANES & ~varianceMask);
        long wide = (filter & ~varianceMask) | (LANES & varianceMask);
        // The changes + 16, and the ones of the wide part + 27, + 18 and + 9
        long filter1 = ((narrow + 0x0404040404040404L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long filter2 = ((narrow + 0x0303030303030303L) >>> 3) & 0x1F1F1F1F1F1F1F1FL;
        long even = (wide & EVEN) * 9L;
        long odd = ((wide >>> 8) & EVEN) * 9L;
        long change0 = average128(even * 3L, odd * 3L);
        long change1 = average128(even << 1, odd << 1);
        long change2 = average128(even, odd);
        long newP2 = p2 + change2 - 0x0909090909090909L;
        long newP1 = p1 + change1 - 0x1212121212121212L;
        long newP0 = p0 + change0 + filter2 - 0x2B2B2B2B2B2B2B2BL;
        long newQ0 = q0 - change0 - filter1 + 0x2B2B2B2B2B2B2B2BL;
        long newQ1 = q1 - change1 + 0x1212121212121212L;
        long newQ2 = q2 - change2 + 0x0909090909090909L;
        if (((wrapped(p2, newP2) | wrapped(p1, newP1) | wrapped(p0, newP0) | wrapped(q0, newQ0) | wrapped(q1, newQ1) | wrapped(q2, newQ2)) & LANES) != 0L) return false;
        rows[P0 - 2] = newP2;
        rows[P0 - 1] = newP1;
        rows[P0] = newP0;
        rows[Q0] = newQ0;
        rows[Q0 + 1] = newQ1;
        rows[Q0 + 2] = newQ2;
        return true;
    }

    /** {@code (sum + 63) >> 7} for sums from 0 to 6885 in lanes of 16 bits. */
    private static long average128(long even, long odd) {
        return (((even + 0x003F003F003F003FL) >>> 7) & EVEN) | ((((odd + 0x003F003F003F003FL) >>> 7) & EVEN) << 8);
    }

    /**
     * Sets the highest bit of lanes that left 0..255. All changes are at most 64, so that's the case when the highest bit changed and the two highest bits are the same. Lanes
     * above a wrapped one can be wrong, because it borrowed from them, but the lowest wrapped one always gets found.
     */
    static long wrapped(long before, long after) {
        return (before ^ after) & ~(after ^ (after << 1));
    }

}
