package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The filters for flat pixels: the wide filter process of AV1 (section 7.14.6.4 of the specification) and VP9 (section 8.8), see {@link DeblockKernels} for the format of the rows. Their size
 * is the number of rows that they look at: 6 (only AV1), 8, 14 (only AV1) or 16 (only VP9).
 */
final class DeblockWideFilters {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;
    /** The largest |p0 - q0| that the filters can calculate with lanes of 8 bits. */
    private static final int MAX_STEP_8 = 39;
    private static final int MAX_STEP_16 = 15;

    private DeblockWideFilters() {
    }

    /**
     * flatMask2 of AV1 and flat2 of VP9: the pixels whose outer rows differ from p0 and q0 by 1 at most. Only valid for pixels whose inner rows are flat too.
     */
    static long findOuterFlat(long[] rows, int size) {
        long p0 = rows[P0];
        long q0 = rows[Q0];
        long p6 = rows[P0 - 6];
        long q6 = rows[Q0 + 6];
        // The filter with a size of 14 has no p7 and q7
        long p7 = (size == 14) ? p6 : rows[P0 - 7];
        long q7 = (size == 14) ? q6 : rows[Q0 + 7];
        long flat = DeblockKernels.checkFlat(p7, p6, rows[P0 - 5], rows[P0 - 4], p0);
        return (flat == 0L) ? 0L : (flat & DeblockKernels.checkFlat(q7, q6, rows[Q0 + 5], rows[Q0 + 4], q0));
    }

    /**
     * Applies a filter. In about half of the calls, only some of the pixels get filtered, so that has to be fast too.<br><br>
     *
     * The callers are only fast if HotSpot inlines this method. It refuses that if the machine code of this method has more than 2500 bytes, and the size changes from start to start. So keep this method
     * small, and don't add loops: HotSpot turns each of them into several ones.
     *
     * @param lanes The pixels to filter. All others keep their values.
     * @param smallSteps If no |p0 - q0| is above {@link #MAX_STEP_16}.
     */
    static void filter(long[] rows, long lanes, int size, boolean smallSteps) {
        if (!smallSteps) {
            long small = lanes & DeblockKernels.checkStep(rows[P0], rows[Q0], (size > 8) ? MAX_STEP_16 : MAX_STEP_8);
            if (small != lanes) DeblockScalarFilter.filterWide(rows, lanes ^ small, (size >> 1) - 1);
            lanes = small;
        }
        long mask = DeblockKernels.spread(lanes);
        switch (size) {
            case 6 -> filter6(rows, mask);
            case 8 -> filter8(rows, mask);
            case 14 -> filter14(rows, mask);
            default -> filter16(rows, mask);
        }
    }

    // The mask has all bits of the lanes to filter. The other lanes could overflow into these ones, so they are 0 in the calculation. The result of 0 is 0, so their old pixels can simply get added at the end.
    //
    // The filters keep a sum per row, which is the previous one plus the pixels that enter the filter minus the ones that leave it. All sums are relative to p0 or q0, and they are negated: with
    // "difference" as the sum of the differences to p0, the new pixel is p0 + ((difference + 4) >> 3), which is the same as p0 - ((131 - difference) >> 3) + 16. That way, the value in front of the
    // shift is 0 to 255, and nothing subtracts a constant. HotSpot needs 4 instructions to get a constant like -16 for all lanes on ARM, but only one for the constants here.

    /** Changes 2 pixels on each side. */
    private static void filter6(long[] rows, long mask) {
        long others = ~mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        // 3 * p2 + 2 * p1 + 2 * p0 + q0
        long sum = 0x8383838383838383L + (p0 << 2) + (p0 << 1) - p2 - ((p2 + p1) << 1) - q0;
        rows[P0 - 1] = (rows[P0 - 1] & others) | average8(sum, p0);
        sum += (p2 << 1) - q0 - q1;
        rows[P0] = (rows[P0] & others) | average8(sum, p0);
        sum += ((q0 - p0) << 3) + p2 + p1 - q1 - q2;
        rows[Q0] = (rows[Q0] & others) | average8(sum, q0);
        sum += p1 + p0 - (q2 << 1);
        rows[Q0 + 1] = (rows[Q0 + 1] & others) | average8(sum, q0);
    }

    /** Changes 3 pixels on each side. HotSpot only inlines methods with up to 325 bytes of bytecode, and this one has nearly 300. */
    private static void filter8(long[] rows, long mask) {
        long others = ~mask;
        long p3 = rows[P0 - 3] & mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        long q3 = rows[Q0 + 3] & mask;
        // 3 * p3 + 2 * p2 + p1 + p0 + q0
        long sum = 0x8383838383838383L + (p0 << 3) - p3 - ((p3 + p2) << 1) - p1 - p0 - q0;
        rows[P0 - 2] = (rows[P0 - 2] & others) | average8(sum, p0);
        sum += p3 + p2 - p1 - q1;
        rows[P0 - 1] = (rows[P0 - 1] & others) | average8(sum, p0);
        sum += p3 + p1 - p0 - q2;
        rows[P0] = (rows[P0] & others) | average8(sum, p0);
        sum += ((q0 - p0) << 3) + p3 + p0 - q0 - q3;
        rows[Q0] = (rows[Q0] & others) | average8(sum, q0);
        sum += p2 + q0 - q1 - q3;
        rows[Q0 + 1] = (rows[Q0 + 1] & others) | average8(sum, q0);
        sum += p1 + q1 - q2 - q3;
        rows[Q0 + 2] = (rows[Q0 + 2] & others) | average8(sum, q0);
    }

    /** Changes 6 pixels on each side. */
    private static void filter14(long[] rows, long mask) {
        long others = ~mask;
        long p6 = rows[P0 - 6] & mask;
        long p5 = rows[P0 - 5] & mask;
        long p4 = rows[P0 - 4] & mask;
        long p3 = rows[P0 - 3] & mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        long q3 = rows[Q0 + 3] & mask;
        long q4 = rows[Q0 + 4] & mask;
        long q5 = rows[Q0 + 5] & mask;
        long q6 = rows[Q0 + 6] & mask;
        // 7 * p6 + 2 * p5 + 2 * p4 + p3 + p2 + p1 + p0 + q0
        long sum = 0x7777777777777777L + (p0 << 4) - (p6 << 3) + p6 - ((p5 + p4) << 1) - p3 - p2 - p1 - p0 - q0;
        rows[P0 - 5] = (rows[P0 - 5] & others) | average16(sum, p0);
        sum += (p6 << 1) - p3 - q1;
        rows[P0 - 4] = (rows[P0 - 4] & others) | average16(sum, p0);
        sum += p6 + p5 - p2 - q2;
        rows[P0 - 3] = (rows[P0 - 3] & others) | average16(sum, p0);
        sum += p6 + p4 - p1 - q3;
        rows[P0 - 2] = (rows[P0 - 2] & others) | average16(sum, p0);
        sum += p6 + p3 - p0 - q4;
        rows[P0 - 1] = (rows[P0 - 1] & others) | average16(sum, p0);
        sum += p6 + p2 - q0 - q5;
        rows[P0] = (rows[P0] & others) | average16(sum, p0);
        sum += ((q0 - p0) << 4) + p6 + p1 - q1 - q6;
        rows[Q0] = (rows[Q0] & others) | average16(sum, q0);
        sum += p5 + p0 - q2 - q6;
        rows[Q0 + 1] = (rows[Q0 + 1] & others) | average16(sum, q0);
        sum += p4 + q0 - q3 - q6;
        rows[Q0 + 2] = (rows[Q0 + 2] & others) | average16(sum, q0);
        sum += p3 + q1 - q4 - q6;
        rows[Q0 + 3] = (rows[Q0 + 3] & others) | average16(sum, q0);
        sum += p2 + q2 - q5 - q6;
        rows[Q0 + 4] = (rows[Q0 + 4] & others) | average16(sum, q0);
        sum += p1 + q3 - (q6 << 1);
        rows[Q0 + 5] = (rows[Q0 + 5] & others) | average16(sum, q0);
    }

    /** Changes 7 pixels on each side. */
    private static void filter16(long[] rows, long mask) {
        long others = ~mask;
        long p7 = rows[P0 - 7] & mask;
        long p6 = rows[P0 - 6] & mask;
        long p5 = rows[P0 - 5] & mask;
        long p4 = rows[P0 - 4] & mask;
        long p3 = rows[P0 - 3] & mask;
        long p2 = rows[P0 - 2] & mask;
        long p1 = rows[P0 - 1] & mask;
        long p0 = rows[P0] & mask;
        long q0 = rows[Q0] & mask;
        long q1 = rows[Q0 + 1] & mask;
        long q2 = rows[Q0 + 2] & mask;
        long q3 = rows[Q0 + 3] & mask;
        long q4 = rows[Q0 + 4] & mask;
        long q5 = rows[Q0 + 5] & mask;
        long q6 = rows[Q0 + 6] & mask;
        long q7 = rows[Q0 + 7] & mask;
        // 7 * p7 + 2 * p6 + p5 + p4 + p3 + p2 + p1 + p0 + q0
        long sum = 0x7777777777777777L + (p0 << 4) - (p7 << 3) + p7 - (p6 << 1) - p5 - p4 - p3 - p2 - p1 - p0 - q0;
        rows[P0 - 6] = (rows[P0 - 6] & others) | average16(sum, p0);
        sum += p7 + p6 - p5 - q1;
        rows[P0 - 5] = (rows[P0 - 5] & others) | average16(sum, p0);
        sum += p7 + p5 - p4 - q2;
        rows[P0 - 4] = (rows[P0 - 4] & others) | average16(sum, p0);
        sum += p7 + p4 - p3 - q3;
        rows[P0 - 3] = (rows[P0 - 3] & others) | average16(sum, p0);
        sum += p7 + p3 - p2 - q4;
        rows[P0 - 2] = (rows[P0 - 2] & others) | average16(sum, p0);
        sum += p7 + p2 - p1 - q5;
        rows[P0 - 1] = (rows[P0 - 1] & others) | average16(sum, p0);
        sum += p7 + p1 - p0 - q6;
        rows[P0] = (rows[P0] & others) | average16(sum, p0);
        sum += ((q0 - p0) << 4) + p7 + p0 - q0 - q7;
        rows[Q0] = (rows[Q0] & others) | average16(sum, q0);
        sum += p6 + q0 - q1 - q7;
        rows[Q0 + 1] = (rows[Q0 + 1] & others) | average16(sum, q0);
        sum += p5 + q1 - q2 - q7;
        rows[Q0 + 2] = (rows[Q0 + 2] & others) | average16(sum, q0);
        sum += p4 + q2 - q3 - q7;
        rows[Q0 + 3] = (rows[Q0 + 3] & others) | average16(sum, q0);
        sum += p3 + q3 - q4 - q7;
        rows[Q0 + 4] = (rows[Q0 + 4] & others) | average16(sum, q0);
        sum += p2 + q4 - q5 - q7;
        rows[Q0 + 5] = (rows[Q0 + 5] & others) | average16(sum, q0);
        sum += p1 + q5 - q6 - q7;
        rows[Q0 + 6] = (rows[Q0 + 6] & others) | average16(sum, q0);
    }

    /** The new pixels for filters with a weight of 8. */
    private static long average8(long sum, long base) {
        return base - ((sum >>> 3) & 0x1F1F1F1F1F1F1F1FL) + 0x1010101010101010L;
    }

    /** The same for filters with a weight of 16: p0 + ((difference + 8) >> 4) is p0 - ((119 - difference) >> 4) + 7. */
    private static long average16(long sum, long base) {
        return base - ((sum >>> 4) & 0x0F0F0F0F0F0F0F0FL) + 0x0707070707070707L;
    }

}
