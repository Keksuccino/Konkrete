package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

/**
 * Filters 4 neighbor pixels along an edge of video with 10 or 12 bits, for {@link ShortDeblockFilter}. The filters are the same as with 8 bits, only the limits and the range of the pixels are larger. The section
 * numbers are the ones of the AV1 specification, VP9 has the same filters in section 8.8.<br><br>
 *
 * Every row of 4 pixels is one long with 16 bits per pixel ("lane"). p0 is the row above a horizontal edge, p1 the one above p0, q0 the row below the edge and so on. {@link #rows} has the rows p7 to p0 and
 * q0 to q7, {@link #P0} and {@link #Q0} are the indexes of the two rows at the edge. Sets of pixels are longs too, and have the highest bit of the lane of every pixel in the set.<br><br>
 *
 * <b>Measuring:</b> Limits are lanes with 0x8000 + limit. {@code limit + difference} and {@code limit - difference} both have the highest bit exactly if the absolute difference isn't above the limit. The lanes of a
 * difference can be negative and then borrow from the next lane, but that's fine as long as the final sum of every lane is 0 to 65535. The largest value that gets measured is 4 * |p0 - q0| + |p1 - q1|. That's up to
 * 20475 with a limit of up to 6177, so there is enough room on both sides.<br><br>
 *
 * <b>Filtering:</b> The largest sum of the wide filters is 16 * 4095 + 8, which just fits into a lane. So all of them have the same code for 10 and 12 bits, without any clamps. The narrow filter has clamps, but
 * they nearly never change something. So its results only get checked, and {@link #filterNarrowClamped} calculates them again if something is outside of the range.
 */
final class ShortDeblockKernels {

    static final int P0 = 7;
    static final int Q0 = 8;
    /** The result of {@link #filter} if {@link #filterOuter} has to follow. */
    static final int NEEDS_OUTER_ROWS = -1;

    /** A 1 in every lane. */
    static final long ONES = 0x0001000100010001L;
    /** The bit of a limit that is still there after adding or subtracting a difference that isn't above the limit. */
    static final long PASS = 0x8000800080008000L;
    /** Removes the bits that came from the next lane after a shift. Pixels never have more bits. */
    static final long PIXELS = 0x0FFF0FFF0FFF0FFFL;
    /** Gets added to the filter value of the narrow filter, so no lane of it is negative. It's -6177 to 6177 with 12 bits. */
    private static final int BIAS = 8192;

    /** How many bits a pixel has more than with 8 bits. */
    private final int extraBits;
    /** Half of the range of a pixel: the narrow filter limits signed values to -half to half - 1. */
    private final int half;
    /** The bits that no valid pixel has. */
    private final long invalidBits;
    /** The limit for flat pixels. */
    private final long flatLimit;

    // The limits of the current pixels, see setLimits
    private long limit;
    private long edgeLimit;
    private long varianceLimit;
    /** If the edge limit allows steps that are so large that the clamps of the filter value matter. */
    private boolean allowsLargeSteps;
    /** If flat pixels are always within the limit. Neighbor rows of them differ by up to 2 times the limit for flat pixels. */
    boolean allowsFlat;

    /** The rows p7 to p0 and q0 to q7. */
    final long[] rows = new long[16];
    private final long[] scratch = new long[16];
    /** The flat pixels between {@link #filter} and {@link #filterOuter}. */
    private long flat;

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    ShortDeblockKernels(int bitDepth) {
        this.extraBits = bitDepth - 8;
        this.half = 1 << (bitDepth - 1);
        this.invalidBits = ~(((2 * this.half) - 1) * ONES);
        this.flatLimit = PASS + ((1L << this.extraBits) * ONES);
    }

    /**
     * Sets the limits for the next pixels.
     *
     * @param index See {@link DeblockLimits#getIndex}. The level must not be 0.
     */
    void setLimits(int index) {
        int level = DeblockLimits.getLevel(index);
        int limit = DeblockLimits.getLimit(DeblockLimits.getSharpness(index), level);
        // Comparing 4 * |p0 - q0| + |p1 - q1| with this limit is the same as comparing |p0 - q0| * 2 + |p1 - q1| / 2 with blimit
        int edgeLimit = (2 * (((2 * (level + 2)) + limit) << this.extraBits)) + 1;
        this.limit = PASS + (((long) limit << this.extraBits) * ONES);
        this.edgeLimit = PASS + (edgeLimit * ONES);
        this.varianceLimit = PASS + (((level >> 4L) << this.extraBits) * ONES);
        // The filter value is never larger than what the edge limit allows, and it still gets 4 added
        this.allowsLargeSteps = (edgeLimit + 4) >= this.half;
        this.allowsFlat = limit >= 2;
    }

    private static long within(long difference, long limit) {
        return (limit + difference) & (limit - difference);
    }

    /** If all 4 pixels get filtered and are flat. Only valid if the limits allow flat pixels ({@link #allowsFlat}). */
    boolean areAllFlat(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long high = this.flatLimit + p0;
        long low = this.flatLimit - p0;
        long flat = (high - p1) & (low + p1) & (high - p2) & (low + p2) & (high - p3) & (low + p3);
        high = this.flatLimit + q0;
        low = this.flatLimit - q0;
        flat &= (high - q1) & (low + q1) & (high - q2) & (low + q2) & (high - q3) & (low + q3);
        long step = (p0 - q0) << 2;
        long outerStep = p1 - q1;
        flat &= within(step + outerStep, this.edgeLimit) & within(step - outerStep, this.edgeLimit);
        return (flat & PASS) == PASS;
    }

    /** Turns a set of pixels into a mask with all bits of their lanes. */
    private static long spread(long lanes) {
        return (lanes << 1) - (lanes >>> 15);
    }

    /** The part of the filter mask process (section 7.14.6.2) that all filter sizes need. Returns the set of pixels to filter. */
    private long checkEdge(long p1, long p0, long q0, long q1) {
        long step = (p0 - q0) << 2;
        long outerStep = p1 - q1;
        return within(step + outerStep, this.edgeLimit) & within(step - outerStep, this.edgeLimit) & within(p1 - p0, this.limit) & within(q1 - q0, this.limit) & PASS;
    }

    /**
     * {@link DeblockType#AV1_4}.
     *
     * @return How many rows changed on each side of the edge, 0 or 2. Only these rows are valid in {@link #rows} then.
     */
    int filter4(long p1, long p0, long q0, long q1) {
        long lanes = this.checkEdge(p1, p0, q0, q1);
        if (lanes == 0L) return 0;
        this.filterNarrow(p1, p0, q0, q1, lanes);
        return 2;
    }

    /**
     * All other types.
     *
     * @param p3 The same as p2 for {@link DeblockType#AV1_6}. That also applies to q3.
     * @return How many rows changed on each side of the edge, and only these rows are valid in {@link #rows} then. Or {@link #NEEDS_OUTER_ROWS} if {@link #filterOuter} has to do the rest.
     */
    int filter(long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3, @NotNull DeblockType type) {
        long lanes = this.checkEdge(p1, p0, q0, q1);
        lanes &= within(p3 - p2, this.limit) & within(p2 - p1, this.limit) & within(q3 - q2, this.limit) & within(q2 - q1, this.limit);
        if (lanes == 0L) return 0;
        // The same as two calls of checkFlat, but HotSpot makes faster code out of it. The bits below PASS are garbage until the sets get combined
        long high = this.flatLimit + p0;
        long low = this.flatLimit - p0;
        long flat = (high - p1) & (low + p1) & (high - p2) & (low + p2) & (high - p3) & (low + p3);
        high = this.flatLimit + q0;
        low = this.flatLimit - q0;
        flat &= (high - q1) & (low + q1) & (high - q2) & (low + q2) & (high - q3) & (low + q3) & lanes;
        if (type.size == 0) flat = 0L;
        if (flat != lanes) {
            this.filterNarrow(p1, p0, q0, q1, lanes ^ flat);
            if (flat == 0L) return 2;
        }
        long[] rows = this.rows;
        if (flat == lanes) {
            rows[P0 - 1] = p1;
            rows[P0] = p0;
            rows[Q0] = q0;
            rows[Q0 + 1] = q1;
        }
        if (type == DeblockType.AV1_6) {
            this.filter6(p2, p1, p0, q0, q1, q2, flat);
            return 2;
        }
        rows[P0 - 3] = p3;
        rows[P0 - 2] = p2;
        rows[Q0 + 2] = q2;
        rows[Q0 + 3] = q3;
        if (type != DeblockType.WIDE_8) {
            this.flat = flat;
            return NEEDS_OUTER_ROWS;
        }
        this.filter8(flat);
        return 3;
    }

    /**
     * Filters the flat pixels of {@link #filter}, after the rows p4 to p7 and q4 to q7 got loaded. {@link DeblockType#AV1_14} doesn't need p7 and q7.
     *
     * @return How many rows changed on each side of the edge.
     */
    int filterOuter(@NotNull DeblockType type) {
        long[] rows = this.rows;
        long p0 = rows[P0];
        long q0 = rows[Q0];
        // The narrow filter only changed pixels that aren't flat
        long flat = this.flat;
        long outerFlat = flat & this.checkFlat(rows[P0 - 6], rows[P0 - 5], rows[P0 - 4], p0) & this.checkFlat(rows[Q0 + 6], rows[Q0 + 5], rows[Q0 + 4], q0);
        if (type == DeblockType.VP9_16) outerFlat &= within(rows[P0 - 7] - p0, this.flatLimit) & within(rows[Q0 + 7] - q0, this.flatLimit);
        if (outerFlat != flat) this.filter8(flat ^ outerFlat);
        if (outerFlat == 0L) return 3;
        if (type == DeblockType.VP9_16) {
            this.filter16(outerFlat);
            return 7;
        }
        this.filter14(outerFlat);
        return 6;
    }

    /** One side of flatMask and flatMask2 (section 7.14.6.2): the pixels of three rows that are nearly the same as the ones of the reference row. The lower bits of the lanes are garbage. */
    private long checkFlat(long row0, long row1, long row2, long reference) {
        long high = this.flatLimit + reference;
        long low = this.flatLimit - reference;
        return (high - row0) & (low + row0) & (high - row1) & (low + row1) & (high - row2) & (low + row2);
    }

    /** The same for four rows. */
    long checkFlat(long row0, long row1, long row2, long row3, long reference) {
        long high = this.flatLimit + reference;
        long low = this.flatLimit - reference;
        return (high - row0) & (low + row0) & (high - row1) & (low + row1) & (high - row2) & (low + row2) & (high - row3) & (low + row3);
    }

    /**
     * The narrow filter process (section 7.14.6.3). Writes the rows p1 to q1.
     *
     * @param lanes The pixels to filter. All others keep their values.
     */
    private void filterNarrow(long p1, long p0, long q0, long q1, long lanes) {
        long mask = spread(lanes);
        // hevMask of these pixels
        long variance = mask & ~spread(within(p1 - p0, this.varianceLimit) & within(q1 - q0, this.varianceLimit) & PASS);
        long step = (q0 & mask) - (p0 & mask);
        long outerStep = (p1 & variance) - (q1 & variance);
        // The value is 0 for all pixels that don't get filtered, and so are all changes
        long filter = step + (step << 1) + outerStep;
        long filter1 = ((filter + ((BIAS + 4) * ONES)) >>> 3) & (0x1FFF * ONES);
        long filter2 = ((filter + ((BIAS + 3) * ONES)) >>> 3) & (0x1FFF * ONES);
        // Pixels with a high edge variance keep p1 and q1. The change can be negative, so both of its parts need the mask
        long change = (((filter1 + ONES) >>> 1) & PIXELS & ~variance) - (((BIAS >> 4) * ONES) & ~variance);
        long newP1 = p1 + change;
        long newP0 = p0 + filter2 - ((BIAS >> 3) * ONES);
        long newQ0 = q0 - filter1 + ((BIAS >> 3) * ONES);
        long newQ1 = q1 - change;
        // If lanes are outside of the range, they also change the lanes above them. But the lowest one of them is always right, and that's enough to notice it
        long results = newP1 | newP0 | newQ0 | newQ1;
        if (this.allowsLargeSteps) results |= (outerStep + (this.half * ONES)) | (filter + (this.half * ONES)) | (filter + ((this.half + 4) * ONES));
        long[] rows = this.rows;
        rows[P0 - 1] = newP1;
        rows[P0] = newP0;
        rows[Q0] = newQ0;
        rows[Q0 + 1] = newQ1;
        if ((results & this.invalidBits) != 0L) this.filterNarrowClamped(p1, p0, q0, q1, lanes, variance);
    }

    /** The narrow filter with all clamps, one pixel after the other. */
    private void filterNarrowClamped(long p1, long p0, long q0, long q1, long lanes, long variance) {
        long[] rows = this.rows;
        rows[P0 - 1] = p1;
        rows[P0] = p0;
        rows[Q0] = q0;
        rows[Q0 + 1] = q1;
        for (long left = lanes; left != 0L; left &= left - 1L) {
            int shift = Long.numberOfTrailingZeros(left) & ~15;
            int pixelP1 = (int) (p1 >>> shift) & 0xFFFF;
            int pixelP0 = (int) (p0 >>> shift) & 0xFFFF;
            int pixelQ0 = (int) (q0 >>> shift) & 0xFFFF;
            int pixelQ1 = (int) (q1 >>> shift) & 0xFFFF;
            boolean high = ((variance >>> shift) & 1L) != 0L;
            int filter = this.clampSigned((high ? this.clampSigned(pixelP1 - pixelQ1) : 0) + (3 * (pixelQ0 - pixelP0)));
            int filter1 = this.clampSigned(filter + 4) >> 3;
            int filter2 = this.clampSigned(filter + 3) >> 3;
            this.setPixel(Q0, shift, pixelQ0 - filter1);
            this.setPixel(P0, shift, pixelP0 + filter2);
            if (!high) {
                filter = (filter1 + 1) >> 1;
                this.setPixel(Q0 + 1, shift, pixelQ1 - filter);
                this.setPixel(P0 - 1, shift, pixelP1 + filter);
            }
        }
    }

    private int clampSigned(int value) {
        return Math.max(-this.half, Math.min(this.half - 1, value));
    }

    private void setPixel(int row, int shift, int value) {
        long pixel = Math.max(0, Math.min((2 * this.half) - 1, value));
        this.rows[row] = (this.rows[row] & ~(0xFFFFL << shift)) | (pixel << shift);
    }

    // The wide filter process (section 7.14.6.4). Every pixel becomes the average of the pixels around it, so the sum for the next pixel is the one of the pixel before it with some differences. The filters
    // calculate all lanes. If not all of them are flat, the results go into another array first.

    private void filter6(long p2, long p1, long p0, long q0, long q1, long q2, long lanes) {
        long[] target = this.selectTarget(lanes);
        long sum = (3L * p2) + ((p1 + p0) << 1) + q0 + (4L * ONES);
        target[P0 - 1] = (sum >>> 3) & PIXELS;
        sum += q1 + q0 - (p2 << 1);
        target[P0] = (sum >>> 3) & PIXELS;
        sum += q2 + q1 - p2 - p1;
        target[Q0] = (sum >>> 3) & PIXELS;
        sum += (q2 << 1) - p1 - p0;
        target[Q0 + 1] = (sum >>> 3) & PIXELS;
        this.mix(target, lanes, 2);
    }

    private void filter8(long lanes) {
        long[] rows = this.rows;
        long[] target = this.selectTarget(lanes);
        long p3 = rows[P0 - 3];
        long p2 = rows[P0 - 2];
        long p1 = rows[P0 - 1];
        long p0 = rows[P0];
        long q0 = rows[Q0];
        long q1 = rows[Q0 + 1];
        long q2 = rows[Q0 + 2];
        long q3 = rows[Q0 + 3];
        long sum = (3L * p3) + (p2 << 1) + p1 + p0 + q0 + (4L * ONES);
        target[P0 - 2] = (sum >>> 3) & PIXELS;
        sum += p1 + q1 - p3 - p2;
        target[P0 - 1] = (sum >>> 3) & PIXELS;
        sum += p0 + q2 - p3 - p1;
        target[P0] = (sum >>> 3) & PIXELS;
        sum += q0 + q3 - p3 - p0;
        target[Q0] = (sum >>> 3) & PIXELS;
        sum += q1 + q3 - p2 - q0;
        target[Q0 + 1] = (sum >>> 3) & PIXELS;
        sum += q2 + q3 - p1 - q1;
        target[Q0 + 2] = (sum >>> 3) & PIXELS;
        this.mix(target, lanes, 3);
    }

    private void filter14(long lanes) {
        long[] rows = this.rows;
        long[] target = this.selectTarget(lanes);
        long p6 = rows[P0 - 6];
        long p5 = rows[P0 - 5];
        long p4 = rows[P0 - 4];
        long p3 = rows[P0 - 3];
        long p2 = rows[P0 - 2];
        long p1 = rows[P0 - 1];
        long p0 = rows[P0];
        long q0 = rows[Q0];
        long q1 = rows[Q0 + 1];
        long q2 = rows[Q0 + 2];
        long q3 = rows[Q0 + 3];
        long q4 = rows[Q0 + 4];
        long q5 = rows[Q0 + 5];
        long q6 = rows[Q0 + 6];
        long sum = (7L * p6) + ((p5 + p4) << 1) + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        target[P0 - 5] = (sum >>> 4) & PIXELS;
        sum += p3 + q1 - (p6 << 1);
        target[P0 - 4] = (sum >>> 4) & PIXELS;
        sum += p2 + q2 - p6 - p5;
        target[P0 - 3] = (sum >>> 4) & PIXELS;
        sum += p1 + q3 - p6 - p4;
        target[P0 - 2] = (sum >>> 4) & PIXELS;
        sum += p0 + q4 - p6 - p3;
        target[P0 - 1] = (sum >>> 4) & PIXELS;
        sum += q0 + q5 - p6 - p2;
        target[P0] = (sum >>> 4) & PIXELS;
        sum += q1 + q6 - p6 - p1;
        target[Q0] = (sum >>> 4) & PIXELS;
        sum += q2 + q6 - p5 - p0;
        target[Q0 + 1] = (sum >>> 4) & PIXELS;
        sum += q3 + q6 - p4 - q0;
        target[Q0 + 2] = (sum >>> 4) & PIXELS;
        sum += q4 + q6 - p3 - q1;
        target[Q0 + 3] = (sum >>> 4) & PIXELS;
        sum += q5 + q6 - p2 - q2;
        target[Q0 + 4] = (sum >>> 4) & PIXELS;
        sum += (q6 << 1) - p1 - q3;
        target[Q0 + 5] = (sum >>> 4) & PIXELS;
        this.mix(target, lanes, 6);
    }

    /** The widest filter of VP9 changes one more pixel on each side, and the pixels next to the center don't count twice. */
    private void filter16(long lanes) {
        long[] rows = this.rows;
        long[] target = this.selectTarget(lanes);
        long p7 = rows[P0 - 7];
        long p6 = rows[P0 - 6];
        long p5 = rows[P0 - 5];
        long p4 = rows[P0 - 4];
        long p3 = rows[P0 - 3];
        long p2 = rows[P0 - 2];
        long p1 = rows[P0 - 1];
        long p0 = rows[P0];
        long q0 = rows[Q0];
        long q1 = rows[Q0 + 1];
        long q2 = rows[Q0 + 2];
        long q3 = rows[Q0 + 3];
        long q4 = rows[Q0 + 4];
        long q5 = rows[Q0 + 5];
        long q6 = rows[Q0 + 6];
        long q7 = rows[Q0 + 7];
        long sum = (7L * p7) + (p6 << 1) + p5 + p4 + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        target[P0 - 6] = (sum >>> 4) & PIXELS;
        sum += p5 + q1 - p6 - p7;
        target[P0 - 5] = (sum >>> 4) & PIXELS;
        sum += p4 + q2 - p5 - p7;
        target[P0 - 4] = (sum >>> 4) & PIXELS;
        sum += p3 + q3 - p4 - p7;
        target[P0 - 3] = (sum >>> 4) & PIXELS;
        sum += p2 + q4 - p3 - p7;
        target[P0 - 2] = (sum >>> 4) & PIXELS;
        sum += p1 + q5 - p2 - p7;
        target[P0 - 1] = (sum >>> 4) & PIXELS;
        sum += p0 + q6 - p1 - p7;
        target[P0] = (sum >>> 4) & PIXELS;
        sum += q0 + q7 - p0 - p7;
        target[Q0] = (sum >>> 4) & PIXELS;
        sum += q1 + q7 - q0 - p6;
        target[Q0 + 1] = (sum >>> 4) & PIXELS;
        sum += q2 + q7 - q1 - p5;
        target[Q0 + 2] = (sum >>> 4) & PIXELS;
        sum += q3 + q7 - q2 - p4;
        target[Q0 + 3] = (sum >>> 4) & PIXELS;
        sum += q4 + q7 - q3 - p3;
        target[Q0 + 4] = (sum >>> 4) & PIXELS;
        sum += q5 + q7 - q4 - p2;
        target[Q0 + 5] = (sum >>> 4) & PIXELS;
        sum += q6 + q7 - q5 - p1;
        target[Q0 + 6] = (sum >>> 4) & PIXELS;
        this.mix(target, lanes, 7);
    }

    private long[] selectTarget(long lanes) {
        return (lanes == PASS) ? this.rows : this.scratch;
    }

    /** Takes over the results of a wide filter for the given pixels, if they are in the other array. */
    private void mix(long[] results, long lanes, int count) {
        long[] rows = this.rows;
        if (results == rows) return;
        long mask = spread(lanes);
        for (int row = Q0 - count; row < (Q0 + count); row++) {
            rows[row] ^= (rows[row] ^ results[row]) & mask;
        }
    }

}
