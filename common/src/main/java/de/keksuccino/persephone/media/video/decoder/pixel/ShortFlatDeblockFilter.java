package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * A faster way for the most common case of {@link ShortDeblockFilter}: 4 neighbor pixels along an edge that are all flat, so all of them get the same wide filter. They are 45 to 80 % of all pixels at the edges with a
 * wide filter, and most of them in videos with a high resolution. See {@link ShortDeblockKernels} for the names of the rows and the format of the pixels, and for the same filters for a part of the pixels.<br><br>
 *
 * The filters are here a second time, once per direction, because that's what makes them fast: nothing goes through the arrays of the kernels, and nothing has to get mixed with the results of other filters. It
 * saves up to half of the time of these pixels, and about 10 % of the time that the whole decoder needs for a 4K video.<br><br>
 *
 * Every filter has two halves, so it doesn't need more registers than there are: the results get stored as soon as possible. For the same reason, positions like {@code position - 16 + stride} are intentionally
 * not in variables: HotSpot would keep these for the whole method, and the method would need a fifth more time.
 */
final class ShortFlatDeblockFilter {

    private static final long ONES = ShortDeblockKernels.ONES;
    private static final long PASS = ShortDeblockKernels.PASS;
    private static final long PIXELS = ShortDeblockKernels.PIXELS;
    private static final long SWAP_1 = ShortDeblockFilter.SWAP_1;
    private static final long SWAP_2 = ShortDeblockFilter.SWAP_2;

    private final ShortDeblockKernels kernels;

    /**
     * @param kernels Have to have the limits of the pixels, and they have to allow flat pixels ({@link ShortDeblockKernels#allowsFlat}).
     */
    ShortFlatDeblockFilter(@NotNull ShortDeblockKernels kernels) {
        this.kernels = kernels;
    }

    /**
     * Filters 4 pixels along a horizontal edge if all of them are flat.
     *
     * @param type One with a size of at least 8.
     * @return False if they aren't. Nothing got written then. That also applies to the other methods.
     */
    boolean filterRows(byte[] pixels, int position, int stride, DeblockType type) {
        long p3 = (long) LONGS.get(pixels, position - (4 * stride));
        long p2 = (long) LONGS.get(pixels, position - (3 * stride));
        long p1 = (long) LONGS.get(pixels, position - (2 * stride));
        long p0 = (long) LONGS.get(pixels, position - stride);
        long q0 = (long) LONGS.get(pixels, position);
        long q1 = (long) LONGS.get(pixels, position + stride);
        long q2 = (long) LONGS.get(pixels, position + (2 * stride));
        long q3 = (long) LONGS.get(pixels, position + (3 * stride));
        if (!this.kernels.areAllFlat(p3, p2, p1, p0, q0, q1, q2, q3)) return false;
        if (type == DeblockType.VP9_16) return this.filterRows16(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
        if (type == DeblockType.AV1_14) return this.filterRows14(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
        filterRows8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
        return true;
    }

    private static void filterRows8(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long sum = (3L * p3) + (p2 << 1) + p1 + p0 + q0 + (4L * ONES);
        LONGS.set(pixels, position - (3 * stride), (sum >>> 3) & PIXELS);
        sum += p1 + q1 - p3 - p2;
        LONGS.set(pixels, position - (2 * stride), (sum >>> 3) & PIXELS);
        sum += p0 + q2 - p3 - p1;
        LONGS.set(pixels, position - stride, (sum >>> 3) & PIXELS);
        sum += q0 + q3 - p3 - p0;
        LONGS.set(pixels, position, (sum >>> 3) & PIXELS);
        sum += q1 + q3 - p2 - q0;
        LONGS.set(pixels, position + stride, (sum >>> 3) & PIXELS);
        sum += q2 + q3 - p1 - q1;
        LONGS.set(pixels, position + (2 * stride), (sum >>> 3) & PIXELS);
    }

    /** Filters 4 pixels along a vertical edge with {@link DeblockType#WIDE_8}. Only if {@link ShortDeblockKernels#areAllFlat} is true for them, and that also applies to the other methods for vertical edges. */
    static void filterColumns8(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long sum = (3L * p3) + (p2 << 1) + p1 + p0 + q0 + (4L * ONES);
        long b = (sum >>> 3) & PIXELS;
        sum += p1 + q1 - p3 - p2;
        long c = (sum >>> 3) & PIXELS;
        sum += p0 + q2 - p3 - p1;
        long d = (sum >>> 3) & PIXELS;
        ShortLanes.setColumns(pixels, position - 8, stride, p3, b, c, d);
        sum += q0 + q3 - p3 - p0;
        long a = (sum >>> 3) & PIXELS;
        sum += q1 + q3 - p2 - q0;
        b = (sum >>> 3) & PIXELS;
        sum += q2 + q3 - p1 - q1;
        c = (sum >>> 3) & PIXELS;
        ShortLanes.setColumns(pixels, position, stride, a, b, c, q3);
    }

    private boolean filterRows14(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long p6 = (long) LONGS.get(pixels, position - (7 * stride));
        long p5 = (long) LONGS.get(pixels, position - (6 * stride));
        long p4 = (long) LONGS.get(pixels, position - (5 * stride));
        long q4 = (long) LONGS.get(pixels, position + (4 * stride));
        long q5 = (long) LONGS.get(pixels, position + (5 * stride));
        long q6 = (long) LONGS.get(pixels, position + (6 * stride));
        long flat = this.kernels.checkFlat(p6, p6, p5, p4, p0) & this.kernels.checkFlat(q6, q6, q5, q4, q0) & PASS;
        if (flat != PASS) {
            // Without any pixels whose outer rows are flat too, all of them get the smaller filter
            if (flat != 0L) return false;
            filterRows8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
            return true;
        }
        long sum = (7L * p6) + ((p5 + p4) << 1) + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        LONGS.set(pixels, position - (6 * stride), (sum >>> 4) & PIXELS);
        sum += p3 + q1 - (p6 << 1);
        LONGS.set(pixels, position - (5 * stride), (sum >>> 4) & PIXELS);
        sum += p2 + q2 - p6 - p5;
        LONGS.set(pixels, position - (4 * stride), (sum >>> 4) & PIXELS);
        sum += p1 + q3 - p6 - p4;
        LONGS.set(pixels, position - (3 * stride), (sum >>> 4) & PIXELS);
        sum += p0 + q4 - p6 - p3;
        LONGS.set(pixels, position - (2 * stride), (sum >>> 4) & PIXELS);
        sum += q0 + q5 - p6 - p2;
        LONGS.set(pixels, position - stride, (sum >>> 4) & PIXELS);
        sum += q1 + q6 - p6 - p1;
        LONGS.set(pixels, position, (sum >>> 4) & PIXELS);
        sum += q2 + q6 - p5 - p0;
        LONGS.set(pixels, position + stride, (sum >>> 4) & PIXELS);
        sum += q3 + q6 - p4 - q0;
        LONGS.set(pixels, position + (2 * stride), (sum >>> 4) & PIXELS);
        sum += q4 + q6 - p3 - q1;
        LONGS.set(pixels, position + (3 * stride), (sum >>> 4) & PIXELS);
        sum += q5 + q6 - p2 - q2;
        LONGS.set(pixels, position + (4 * stride), (sum >>> 4) & PIXELS);
        sum += (q6 << 1) - p1 - q3;
        LONGS.set(pixels, position + (5 * stride), (sum >>> 4) & PIXELS);
        return true;
    }

    /** {@link DeblockType#AV1_14} for a vertical edge. */
    boolean filterColumns14(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long a = (long) LONGS.get(pixels, position - 16);
        long b = (long) LONGS.get(pixels, position - 16 + stride);
        long c = (long) LONGS.get(pixels, position - 16 + (2 * stride));
        long d = (long) LONGS.get(pixels, position - 16 + (3 * stride));
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long p7 = (a & SWAP_2) | (c << 32);
        long p6 = (b & SWAP_2) | (d << 32);
        long p5 = (a >>> 32) | (c & ~SWAP_2);
        long p4 = (b >>> 32) | (d & ~SWAP_2);
        a = (long) LONGS.get(pixels, position + 8);
        b = (long) LONGS.get(pixels, position + 8 + stride);
        c = (long) LONGS.get(pixels, position + 8 + (2 * stride));
        d = (long) LONGS.get(pixels, position + 8 + (3 * stride));
        swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long q4 = (a & SWAP_2) | (c << 32);
        long q5 = (b & SWAP_2) | (d << 32);
        long q6 = (a >>> 32) | (c & ~SWAP_2);
        long q7 = (b >>> 32) | (d & ~SWAP_2);
        long flat = this.kernels.checkFlat(p6, p6, p5, p4, p0) & this.kernels.checkFlat(q6, q6, q5, q4, q0) & PASS;
        if (flat != PASS) {
            // Without any pixels whose outer rows are flat too, all of them get the smaller filter
            if (flat != 0L) return false;
            filterColumns8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
            return true;
        }
        long sum = (7L * p6) + ((p5 + p4) << 1) + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        c = (sum >>> 4) & PIXELS;
        sum += p3 + q1 - (p6 << 1);
        d = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position - 16, stride, p7, p6, c, d);
        sum += p2 + q2 - p6 - p5;
        a = (sum >>> 4) & PIXELS;
        sum += p1 + q3 - p6 - p4;
        b = (sum >>> 4) & PIXELS;
        sum += p0 + q4 - p6 - p3;
        c = (sum >>> 4) & PIXELS;
        sum += q0 + q5 - p6 - p2;
        d = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position - 8, stride, a, b, c, d);
        sum += q1 + q6 - p6 - p1;
        a = (sum >>> 4) & PIXELS;
        sum += q2 + q6 - p5 - p0;
        b = (sum >>> 4) & PIXELS;
        sum += q3 + q6 - p4 - q0;
        c = (sum >>> 4) & PIXELS;
        sum += q4 + q6 - p3 - q1;
        d = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position, stride, a, b, c, d);
        sum += q5 + q6 - p2 - q2;
        a = (sum >>> 4) & PIXELS;
        sum += (q6 << 1) - p1 - q3;
        b = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position + 8, stride, a, b, q6, q7);
        return true;
    }

    private boolean filterRows16(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long p7 = (long) LONGS.get(pixels, position - (8 * stride));
        long p6 = (long) LONGS.get(pixels, position - (7 * stride));
        long p5 = (long) LONGS.get(pixels, position - (6 * stride));
        long p4 = (long) LONGS.get(pixels, position - (5 * stride));
        long q4 = (long) LONGS.get(pixels, position + (4 * stride));
        long q5 = (long) LONGS.get(pixels, position + (5 * stride));
        long q6 = (long) LONGS.get(pixels, position + (6 * stride));
        long q7 = (long) LONGS.get(pixels, position + (7 * stride));
        long flat = this.kernels.checkFlat(p7, p6, p5, p4, p0) & this.kernels.checkFlat(q7, q6, q5, q4, q0) & PASS;
        if (flat != PASS) {
            // Without any pixels whose outer rows are flat too, all of them get the smaller filter
            if (flat != 0L) return false;
            filterRows8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
            return true;
        }
        long sum = (7L * p7) + (p6 << 1) + p5 + p4 + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        LONGS.set(pixels, position - (7 * stride), (sum >>> 4) & PIXELS);
        sum += p5 + q1 - p6 - p7;
        LONGS.set(pixels, position - (6 * stride), (sum >>> 4) & PIXELS);
        sum += p4 + q2 - p5 - p7;
        LONGS.set(pixels, position - (5 * stride), (sum >>> 4) & PIXELS);
        sum += p3 + q3 - p4 - p7;
        LONGS.set(pixels, position - (4 * stride), (sum >>> 4) & PIXELS);
        sum += p2 + q4 - p3 - p7;
        LONGS.set(pixels, position - (3 * stride), (sum >>> 4) & PIXELS);
        sum += p1 + q5 - p2 - p7;
        LONGS.set(pixels, position - (2 * stride), (sum >>> 4) & PIXELS);
        sum += p0 + q6 - p1 - p7;
        LONGS.set(pixels, position - stride, (sum >>> 4) & PIXELS);
        sum += q0 + q7 - p0 - p7;
        LONGS.set(pixels, position, (sum >>> 4) & PIXELS);
        sum += q1 + q7 - q0 - p6;
        LONGS.set(pixels, position + stride, (sum >>> 4) & PIXELS);
        sum += q2 + q7 - q1 - p5;
        LONGS.set(pixels, position + (2 * stride), (sum >>> 4) & PIXELS);
        sum += q3 + q7 - q2 - p4;
        LONGS.set(pixels, position + (3 * stride), (sum >>> 4) & PIXELS);
        sum += q4 + q7 - q3 - p3;
        LONGS.set(pixels, position + (4 * stride), (sum >>> 4) & PIXELS);
        sum += q5 + q7 - q4 - p2;
        LONGS.set(pixels, position + (5 * stride), (sum >>> 4) & PIXELS);
        sum += q6 + q7 - q5 - p1;
        LONGS.set(pixels, position + (6 * stride), (sum >>> 4) & PIXELS);
        return true;
    }

    /** {@link DeblockType#VP9_16} for a vertical edge. */
    boolean filterColumns16(byte[] pixels, int position, int stride, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        long a = (long) LONGS.get(pixels, position - 16);
        long b = (long) LONGS.get(pixels, position - 16 + stride);
        long c = (long) LONGS.get(pixels, position - 16 + (2 * stride));
        long d = (long) LONGS.get(pixels, position - 16 + (3 * stride));
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long p7 = (a & SWAP_2) | (c << 32);
        long p6 = (b & SWAP_2) | (d << 32);
        long p5 = (a >>> 32) | (c & ~SWAP_2);
        long p4 = (b >>> 32) | (d & ~SWAP_2);
        a = (long) LONGS.get(pixels, position + 8);
        b = (long) LONGS.get(pixels, position + 8 + stride);
        c = (long) LONGS.get(pixels, position + 8 + (2 * stride));
        d = (long) LONGS.get(pixels, position + 8 + (3 * stride));
        swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long q4 = (a & SWAP_2) | (c << 32);
        long q5 = (b & SWAP_2) | (d << 32);
        long q6 = (a >>> 32) | (c & ~SWAP_2);
        long q7 = (b >>> 32) | (d & ~SWAP_2);
        long flat = this.kernels.checkFlat(p7, p6, p5, p4, p0) & this.kernels.checkFlat(q7, q6, q5, q4, q0) & PASS;
        if (flat != PASS) {
            // Without any pixels whose outer rows are flat too, all of them get the smaller filter
            if (flat != 0L) return false;
            filterColumns8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
            return true;
        }
        long sum = (7L * p7) + (p6 << 1) + p5 + p4 + p3 + p2 + p1 + p0 + q0 + (8L * ONES);
        a = (sum >>> 4) & PIXELS;
        sum += p5 + q1 - p6 - p7;
        b = (sum >>> 4) & PIXELS;
        sum += p4 + q2 - p5 - p7;
        c = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position - 16, stride, p7, a, b, c);
        sum += p3 + q3 - p4 - p7;
        a = (sum >>> 4) & PIXELS;
        sum += p2 + q4 - p3 - p7;
        b = (sum >>> 4) & PIXELS;
        sum += p1 + q5 - p2 - p7;
        c = (sum >>> 4) & PIXELS;
        sum += p0 + q6 - p1 - p7;
        d = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position - 8, stride, a, b, c, d);
        sum += q0 + q7 - p0 - p7;
        a = (sum >>> 4) & PIXELS;
        sum += q1 + q7 - q0 - p6;
        b = (sum >>> 4) & PIXELS;
        sum += q2 + q7 - q1 - p5;
        c = (sum >>> 4) & PIXELS;
        sum += q3 + q7 - q2 - p4;
        d = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position, stride, a, b, c, d);
        sum += q4 + q7 - q3 - p3;
        a = (sum >>> 4) & PIXELS;
        sum += q5 + q7 - q4 - p2;
        b = (sum >>> 4) & PIXELS;
        sum += q6 + q7 - q5 - p1;
        c = (sum >>> 4) & PIXELS;
        ShortLanes.setColumns(pixels, position + 8, stride, a, b, c, q7);
        return true;
    }

}
