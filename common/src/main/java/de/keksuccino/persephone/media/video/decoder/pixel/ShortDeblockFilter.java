package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The deblocking filters of AV1 and VP9 for video with 10 and 12 bits, for horizontal and vertical edges. {@link DeblockRows} and {@link DeblockColumns} do the same for 8 bits. This class loads and stores the pixels
 * around the edges, {@link ShortDeblockKernels} calculates with them. Pixels that are all flat have a faster way, {@link ShortFlatDeblockFilter}. One object per thread.<br><br>
 *
 * It works with 4 pixels along an edge at once, so a piece with 8 pixels has two halves. For vertical edges, the pixels get transposed, so the columns next to the edge become rows. That works with swaps: the two
 * squares of 1x1 or 2x2 pixels at both sides of a diagonal change their places, for all such pairs in two rows at once.<br><br>
 *
 * Positions and strides count bytes.
 */
public final class ShortDeblockFilter {

    private static final int P0 = ShortDeblockKernels.P0;
    private static final int Q0 = ShortDeblockKernels.Q0;

    /** The pixels of the squares with 1 and 2 pixels that get swapped. */
    static final long SWAP_1 = 0x0000FFFF0000FFFFL;
    static final long SWAP_2 = 0x00000000FFFFFFFFL;

    private final ShortDeblockKernels kernels;
    private final ShortFlatDeblockFilter flatFilter;
    /** If the current pixels could be something for the {@link #flatFilter}. */
    private boolean canBeFlat;

    /**
     * @param bitDepth Bits per pixel, 10 or 12.
     */
    public ShortDeblockFilter(int bitDepth) {
        this.kernels = new ShortDeblockKernels(bitDepth);
        this.flatFilter = new ShortFlatDeblockFilter(this.kernels);
    }

    /**
     * Filters neighbor pieces of a horizontal edge with 8 pixels each. It only writes the rows that the type can change.
     *
     * @param position Index of the first pixel below the edge.
     * @param count Number of pieces.
     * @param type Not the ones that only VP8 has.
     * @param firstLimits The limits for the left half of every piece, see {@link DeblockLimits#getIndex}. If the level is 0, these pixels don't change.
     * @param secondLimits The same for the right half.
     */
    public void filterRows(byte @NotNull [] pixels, int position, int stride, int count, @NotNull DeblockType type, int firstLimits, int secondLimits) {
        if (firstLimits == secondLimits) {
            this.filterRows(pixels, position, stride, 2 * count, 8, type, firstLimits);
        } else {
            this.filterRows(pixels, position, stride, count, 16, type, firstLimits);
            this.filterRows(pixels, position + 8, stride, count, 16, type, secondLimits);
        }
    }

    /**
     * Filters neighbor pieces of a vertical edge with 8 pixels each. It can also write pixels that don't change: up to 4 on each side of the edge, and 8 for the types that look at more than 4.
     *
     * @param position Index of the first pixel on the right side of the edge.
     * @param count Number of pieces, from the top to the bottom.
     * @param type Not the ones that only VP8 has.
     * @param firstLimits The limits for the upper half of every piece, see {@link DeblockLimits#getIndex}. If the level is 0, these pixels don't change.
     * @param secondLimits The same for the lower half.
     */
    public void filterColumns(byte @NotNull [] pixels, int position, int stride, int count, @NotNull DeblockType type, int firstLimits, int secondLimits) {
        if (firstLimits == secondLimits) {
            this.filterColumns(pixels, position, stride, 2 * count, 4 * stride, type, firstLimits);
        } else {
            this.filterColumns(pixels, position, stride, count, 8 * stride, type, firstLimits);
            this.filterColumns(pixels, position + (4 * stride), stride, count, 8 * stride, type, secondLimits);
        }
    }

    /** Prepares everything for the next pixels. Returns false if they don't get filtered. */
    private boolean setLimits(DeblockType type, int limits) {
        if (DeblockLimits.getLevel(limits) == 0) return false;
        this.kernels.setLimits(limits);
        this.canBeFlat = (type.size >= 8) && this.kernels.allowsFlat;
        return true;
    }

    /** Filters halves of pieces with the same limits. The distance is the one between two halves. */
    private void filterRows(byte[] pixels, int position, int stride, int count, int distance, DeblockType type, int limits) {
        if (!this.setLimits(type, limits)) return;
        for (int i = 0; i < count; i++, position += distance) {
            if (!this.canBeFlat || !this.flatFilter.filterRows(pixels, position, stride, type)) this.filterRows(pixels, position, stride, type);
        }
    }

    private void filterColumns(byte[] pixels, int position, int stride, int count, int distance, DeblockType type, int limits) {
        if (!this.setLimits(type, limits)) return;
        for (int i = 0; i < count; i++, position += distance) {
            if (type == DeblockType.AV1_4) this.filterColumns4(pixels, position, stride);
            else this.filterColumns(pixels, position, stride, type);
        }
    }

    // The methods below intentionally contain all loads and stores of a half, so they are too large for inlining. As a part of the loops, HotSpot would try to keep even more values in registers

    private void filterRows(byte[] pixels, int position, int stride, DeblockType type) {
        long p1 = (long) LONGS.get(pixels, position - (2 * stride));
        long p0 = (long) LONGS.get(pixels, position - stride);
        long q0 = (long) LONGS.get(pixels, position);
        long q1 = (long) LONGS.get(pixels, position + stride);
        int changedRows;
        if (type == DeblockType.AV1_4) {
            changedRows = this.kernels.filter4(p1, p0, q0, q1);
        } else {
            long p2 = (long) LONGS.get(pixels, position - (3 * stride));
            long q2 = (long) LONGS.get(pixels, position + (2 * stride));
            long p3 = (type == DeblockType.AV1_6) ? p2 : (long) LONGS.get(pixels, position - (4 * stride));
            long q3 = (type == DeblockType.AV1_6) ? q2 : (long) LONGS.get(pixels, position + (3 * stride));
            changedRows = this.kernels.filter(p3, p2, p1, p0, q0, q1, q2, q3, type);
        }
        if (changedRows == 0) return;
        long[] rows = this.kernels.rows;
        if (changedRows == ShortDeblockKernels.NEEDS_OUTER_ROWS) {
            for (int i = 4; i < 8; i++) {
                if ((i == 7) && (type == DeblockType.AV1_14)) break;
                rows[P0 - i] = (long) LONGS.get(pixels, position - ((i + 1) * stride));
                rows[Q0 + i] = (long) LONGS.get(pixels, position + (i * stride));
            }
            changedRows = this.kernels.filterOuter(type);
        }
        LONGS.set(pixels, position - (2 * stride), rows[P0 - 1]);
        LONGS.set(pixels, position - stride, rows[P0]);
        LONGS.set(pixels, position, rows[Q0]);
        LONGS.set(pixels, position + stride, rows[Q0 + 1]);
        for (int i = 2; i < changedRows; i++) {
            LONGS.set(pixels, position - ((i + 1) * stride), rows[P0 - i]);
            LONGS.set(pixels, position + (i * stride), rows[Q0 + i]);
        }
    }

    /** {@link DeblockType#AV1_4} only needs 2 columns on each side. */
    private void filterColumns4(byte[] pixels, int position, int stride) {
        int left = position - 4;
        long a = (long) LONGS.get(pixels, left);
        long b = (long) LONGS.get(pixels, left + stride);
        long c = (long) LONGS.get(pixels, left + (2 * stride));
        long d = (long) LONGS.get(pixels, left + (3 * stride));
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long p1 = (a & SWAP_2) | (c << 32);
        long p0 = (b & SWAP_2) | (d << 32);
        long q0 = (a >>> 32) | (c & ~SWAP_2);
        long q1 = (b >>> 32) | (d & ~SWAP_2);
        if (this.kernels.filter4(p1, p0, q0, q1) != 0) store(this.kernels.rows, P0 - 1, pixels, left, stride);
    }

    private void filterColumns(byte[] pixels, int position, int stride, DeblockType type) {
        long a = (long) LONGS.get(pixels, position - 8);
        long b = (long) LONGS.get(pixels, position - 8 + stride);
        long c = (long) LONGS.get(pixels, position - 8 + (2 * stride));
        long d = (long) LONGS.get(pixels, position - 8 + (3 * stride));
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long p3 = (a & SWAP_2) | (c << 32);
        long p2 = (b & SWAP_2) | (d << 32);
        long p1 = (a >>> 32) | (c & ~SWAP_2);
        long p0 = (b >>> 32) | (d & ~SWAP_2);
        a = (long) LONGS.get(pixels, position);
        b = (long) LONGS.get(pixels, position + stride);
        c = (long) LONGS.get(pixels, position + (2 * stride));
        d = (long) LONGS.get(pixels, position + (3 * stride));
        swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        long q0 = (a & SWAP_2) | (c << 32);
        long q1 = (b & SWAP_2) | (d << 32);
        long q2 = (a >>> 32) | (c & ~SWAP_2);
        long q3 = (b >>> 32) | (d & ~SWAP_2);
        if (this.canBeFlat && this.kernels.areAllFlat(p3, p2, p1, p0, q0, q1, q2, q3)) {
            if (type == DeblockType.WIDE_8) {
                ShortFlatDeblockFilter.filterColumns8(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3);
                return;
            }
            if ((type == DeblockType.VP9_16) ? this.flatFilter.filterColumns16(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3) : this.flatFilter.filterColumns14(pixels, position, stride, p3, p2, p1, p0, q0, q1, q2, q3)) return;
        }
        this.filterMixedColumns(pixels, position, stride, type, p3, p2, p1, p0, q0, q1, q2, q3);
    }

    /** The rest of {@link #filterColumns} for pixels that aren't all flat. */
    private void filterMixedColumns(byte[] pixels, int position, int stride, DeblockType type, long p3, long p2, long p1, long p0, long q0, long q1, long q2, long q3) {
        boolean only3 = type == DeblockType.AV1_6;
        int changedColumns = this.kernels.filter(only3 ? p2 : p3, p2, p1, p0, q0, q1, q2, only3 ? q2 : q3, type);
        if (changedColumns == 0) return;
        long[] columns = this.kernels.rows;
        if (changedColumns == ShortDeblockKernels.NEEDS_OUTER_ROWS) {
            load(columns, P0 - 7, pixels, position - 16, stride);
            load(columns, Q0 + 4, pixels, position + 8, stride);
            changedColumns = this.kernels.filterOuter(type);
            if (changedColumns > 3) {
                store(columns, P0 - 7, pixels, position - 16, stride);
                store(columns, Q0 + 4, pixels, position + 8, stride);
            }
        } else {
            // These didn't change, but they get stored too
            columns[P0 - 3] = p3;
            columns[Q0 + 3] = q3;
            if (changedColumns == 2) {
                columns[P0 - 2] = p2;
                columns[Q0 + 2] = q2;
            }
        }
        store(columns, P0 - 3, pixels, position - 8, stride);
        store(columns, Q0, pixels, position, stride);
    }

    /** Loads 4 columns with a height of 4 pixels as 4 rows. */
    private static void load(long[] columns, int target, byte[] pixels, int position, int stride) {
        long a = (long) LONGS.get(pixels, position);
        long b = (long) LONGS.get(pixels, position + stride);
        long c = (long) LONGS.get(pixels, position + (2 * stride));
        long d = (long) LONGS.get(pixels, position + (3 * stride));
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        columns[target] = (a & SWAP_2) | (c << 32);
        columns[target + 1] = (b & SWAP_2) | (d << 32);
        columns[target + 2] = (a >>> 32) | (c & ~SWAP_2);
        columns[target + 3] = (b >>> 32) | (d & ~SWAP_2);
    }

    /** Transposes 4 rows back into 4 columns. */
    private static void store(long[] columns, int source, byte[] pixels, int position, int stride) {
        long a = columns[source];
        long b = columns[source + 1];
        long c = columns[source + 2];
        long d = columns[source + 3];
        long swap = ((a >>> 16) ^ b) & SWAP_1; a ^= swap << 16; b ^= swap;
        swap = ((c >>> 16) ^ d) & SWAP_1; c ^= swap << 16; d ^= swap;
        LONGS.set(pixels, position, (a & SWAP_2) | (c << 32));
        LONGS.set(pixels, position + stride, (b & SWAP_2) | (d << 32));
        LONGS.set(pixels, position + (2 * stride), (a >>> 32) | (c & ~SWAP_2));
        LONGS.set(pixels, position + (3 * stride), (b >>> 32) | (d & ~SWAP_2));
    }

}
