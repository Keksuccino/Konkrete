package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * Filters 8 neighbor pixels along an edge. {@link DeblockRows} and {@link DeblockColumns} load the rows of pixels on both sides of the edge and store the changed ones. See
 * {@link DeblockKernels} for the names of the rows.<br><br>
 *
 * All filter methods return how many rows changed on each side of the edge, and only these rows are valid in {@link #rows} then.
 */
final class DeblockPiece {

    /** The result of {@link #filter} if {@link #filterOuter} has to follow. */
    static final int NEEDS_OUTER_ROWS = -1;

    private static final long LANES = DeblockKernels.LANES;
    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    /** The rows p7 to p0 and q0 to q7. */
    final long[] rows = new long[DeblockKernels.ROWS];
    private final long[] scratch = new long[DeblockKernels.ROWS];
    /** The flat pixels between {@link #filter} and {@link #filterOuter}. */
    private long flat;
    /** If the current pixels are smooth, see {@link DeblockSmoothKernels}. */
    private boolean smooth;

    /** If the filters of a {@link DeblockType} that doesn't have wider ones can change any pixels. Without a step at the edge, the filter value of all pixels is 0. */
    static boolean hasStep(long p1, long p0, long q0, long q1) {
        return ((p0 ^ q0) | (p1 ^ q1)) != 0L;
    }

    /** {@link DeblockType#AV1_4}. */
    int filter4(long p1, long p0, long q0, long q1, DeblockLimits limits) {
        if (DeblockSmoothKernels.isSmooth(p1, p0, q0, q1, limits)) {
            DeblockSmoothKernels.filterNarrow(this.rows, p1, p0, q0, q1, LANES, limits);
            return 2;
        }
        long lanes = DeblockKernels.measure4(p1, p0, q0, q1, limits);
        if (lanes == 0L) return 0;
        DeblockKernels.filterNarrow(this.rows, p1, p0, q0, q1, lanes, limits);
        return 2;
    }

    /**
     * Applies all other filters. This method is intentionally not split into smaller ones, because HotSpot doesn't inline methods with more than 325 bytes of bytecode. As a part of the methods that
     * load and store the pixels, there would be a lot more values than registers, and half of the machine code would only move them from and to the stack.
     *
     * @param p3 The same as p2 for {@link DeblockType#AV1_6}. That also applies to q3.
     * @return {@link #NEEDS_OUTER_ROWS} if {@link #filterOuter} has to do the rest.
     */
    int filter(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, DeblockType type, DeblockLimits limits) {
        int size = type.size;
        long lanes = LANES;
        long flat = 0L;
        boolean smooth = DeblockSmoothKernels.isCenterSmooth(p0, q0, limits);
        if (smooth && (size > 0)) flat = DeblockSmoothKernels.findFlat(p3, p2, p1, p0, q0, q1, q2, q3);
        // If all pixels are flat, the sides are smooth too
        if (((flat != LANES) || !limits.allowsFlat) && (!smooth || !DeblockSmoothKernels.areSidesSmooth(p3, p2, p1, p0, q0, q1, q2, q3, limits))) {
            long measured = DeblockKernels.measure8(p3, p2, p1, p0, q0, q1, q2, q3, limits, size > 0);
            if (measured == 0L) return 0;
            flat = DeblockKernels.getFlat(measured);
            lanes &= measured;
            smooth = false;
        }
        long[] rows = this.rows;
        if (type == DeblockType.VP8_MACROBLOCK) {
            if (!smooth || !DeblockSmoothKernels.filterMacroblockEdge(rows, p2, p1, p0, q0, q1, q2, limits)) DeblockKernels.filterMacroblockEdge(rows, p2, p1, p0, q0, q1, q2, lanes, limits);
            return 3;
        }
        if (flat != 0L) {
            rows[P0 - 3] = p3;
            rows[P0 - 2] = p2;
            rows[P0 - 1] = p1;
            rows[P0] = p0;
            rows[Q0] = q0;
            rows[Q0 + 1] = q1;
            rows[Q0 + 2] = q2;
            rows[Q0 + 3] = q3;
        }
        if (flat != lanes) {
            if (smooth) DeblockSmoothKernels.filterNarrow(rows, p1, p0, q0, q1, lanes ^ flat, limits);
            else DeblockKernels.filterNarrow(rows, p1, p0, q0, q1, lanes ^ flat, limits);
            if (flat == 0L) return 2;
        }
        if (size > 8) {
            this.flat = flat;
            this.smooth = smooth;
            return NEEDS_OUTER_ROWS;
        }
        DeblockWideFilters.filter(rows, this.scratch, flat, size, smooth);
        return (size == 6) ? 2 : 3;
    }

    /** If all rows that a filter looks at are the same, so it wouldn't change anything. That happens a lot in areas without details. */
    private static boolean isUniform(long[] rows, int size) {
        long p0 = rows[P0];
        if (((rows[P0 - 3] ^ p0) | (rows[P0 - 2] ^ p0) | (rows[P0 - 1] ^ p0) | (rows[Q0] ^ p0) | (rows[Q0 + 1] ^ p0) | (rows[Q0 + 2] ^ p0) | (rows[Q0 + 3] ^ p0)) != 0L) return false;
        long outer = (rows[P0 - 6] ^ p0) | (rows[P0 - 5] ^ p0) | (rows[P0 - 4] ^ p0) | (rows[Q0 + 4] ^ p0) | (rows[Q0 + 5] ^ p0) | (rows[Q0 + 6] ^ p0);
        if (size == 16) outer |= (rows[P0 - 7] ^ p0) | (rows[Q0 + 7] ^ p0);
        return outer == 0L;
    }

    /** Filters the flat pixels of {@link #filter}, after the rows p4 to p7 and q4 to q7 got loaded. {@link DeblockType#AV1_14} doesn't need p7 and q7. */
    int filterOuter(DeblockType type) {
        int size = type.size;
        if (isUniform(this.rows, size)) return 0;
        long flat = this.flat;
        long outerFlat = ((flat == LANES) && this.smooth && DeblockSmoothKernels.isOuterFlat(this.rows, size)) ? LANES : (flat & DeblockWideFilters.findOuterFlat(this.rows, size));
        if (outerFlat != flat) DeblockWideFilters.filter(this.rows, this.scratch, flat ^ outerFlat, 8, this.smooth);
        if (outerFlat == 0L) return 3;
        DeblockWideFilters.filter(this.rows, this.scratch, outerFlat, size, this.smooth);
        return (size >> 1) - 1;
    }

}
