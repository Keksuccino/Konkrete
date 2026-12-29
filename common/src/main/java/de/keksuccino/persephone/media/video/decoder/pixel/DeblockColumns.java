package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.INTS;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * Does the same as {@link DeblockRows} for vertical edges: transposes the pixels, so the columns next to the edge become rows. One object per thread.<br><br>
 *
 * Transposing works with swaps: the two squares of 1x1, 2x2 or 4x4 pixels at both sides of a diagonal change their places, for all such pairs in two rows at once.
 */
public final class DeblockColumns {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    /** The pixels of the squares with 1, 2 and 4 pixels that get swapped. */
    private static final long SWAP_1 = 0x00FF00FF00FF00FFL;
    private static final long SWAP_2 = 0x0000FFFF0000FFFFL;
    private static final long SWAP_4 = 0x00000000FFFFFFFFL;

    /** The columns are the rows of the piece. */
    private final DeblockPiece piece = new DeblockPiece();

    /**
     * Filters neighbor pieces of an edge with 8 pixels each.
     *
     * @param position Index of the first pixel on the right side of the edge.
     * @param count Number of pieces, from the top to the bottom.
     */
    public void filter(byte @NotNull [] pixels, int position, int stride, int count, @NotNull DeblockType type, @NotNull DeblockLimits limits) {
        for (int i = 0; i < count; i++, position += 8 * stride) {
            if (type == DeblockType.AV1_4) this.filterPiece4(pixels, position, stride, limits);
            else this.filterPiece(pixels, position, stride, type, limits);
        }
    }

    /** Filters a single piece with {@link DeblockType#AV1_4}. */
    private void filterPiece4(byte[] pixels, int position, int stride, DeblockLimits limits) {
        int upper = position - 2;
        int lower = upper + (4 * stride);
        long p1 = ((int) INTS.get(pixels, upper) & SWAP_4) | ((long) (int) INTS.get(pixels, lower) << 32);
        long p0 = ((int) INTS.get(pixels, upper + stride) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + stride) << 32);
        long q0 = ((int) INTS.get(pixels, upper + (2 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (2 * stride)) << 32);
        long q1 = ((int) INTS.get(pixels, upper + (3 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (3 * stride)) << 32);
        long swap = ((p1 >>> 8) ^ p0) & SWAP_1; p1 ^= swap << 8; p0 ^= swap;
        swap = ((q0 >>> 8) ^ q1) & SWAP_1; q0 ^= swap << 8; q1 ^= swap;
        swap = ((p1 >>> 16) ^ q0) & SWAP_2; p1 ^= swap << 16; q0 ^= swap;
        swap = ((p0 >>> 16) ^ q1) & SWAP_2; p0 ^= swap << 16; q1 ^= swap;
        if (DeblockPiece.hasStep(p1, p0, q0, q1) && (this.piece.filter4(p1, p0, q0, q1, limits) != 0)) store(this.piece.rows, 2, pixels, position, stride);
    }

    /** Filters a single piece with any other type. */
    private void filterPiece(byte[] pixels, int position, int stride, DeblockType type, DeblockLimits limits) {
        int upper = position - 4;
        int lower = upper + (4 * stride);
        long a = (long) LONGS.get(pixels, upper);
        long b = (long) LONGS.get(pixels, upper + stride);
        long c = (long) LONGS.get(pixels, upper + (2 * stride));
        long d = (long) LONGS.get(pixels, upper + (3 * stride));
        long e = (long) LONGS.get(pixels, lower);
        long f = (long) LONGS.get(pixels, lower + stride);
        long g = (long) LONGS.get(pixels, lower + (2 * stride));
        long h = (long) LONGS.get(pixels, lower + (3 * stride));
        long p3 = (a & SWAP_4) | (e << 32);
        long p2 = (b & SWAP_4) | (f << 32);
        long p1 = (c & SWAP_4) | (g << 32);
        long p0 = (d & SWAP_4) | (h << 32);
        long q0 = (a >>> 32) | (e & ~SWAP_4);
        long q1 = (b >>> 32) | (f & ~SWAP_4);
        long q2 = (c >>> 32) | (g & ~SWAP_4);
        long q3 = (d >>> 32) | (h & ~SWAP_4);
        long swap = ((p3 >>> 8) ^ p2) & SWAP_1; p3 ^= swap << 8; p2 ^= swap;
        swap = ((p1 >>> 8) ^ p0) & SWAP_1; p1 ^= swap << 8; p0 ^= swap;
        swap = ((q0 >>> 8) ^ q1) & SWAP_1; q0 ^= swap << 8; q1 ^= swap;
        swap = ((q2 >>> 8) ^ q3) & SWAP_1; q2 ^= swap << 8; q3 ^= swap;
        swap = ((p3 >>> 16) ^ p1) & SWAP_2; p3 ^= swap << 16; p1 ^= swap;
        swap = ((p2 >>> 16) ^ p0) & SWAP_2; p2 ^= swap << 16; p0 ^= swap;
        swap = ((q0 >>> 16) ^ q2) & SWAP_2; q0 ^= swap << 16; q2 ^= swap;
        swap = ((q1 >>> 16) ^ q3) & SWAP_2; q1 ^= swap << 16; q3 ^= swap;

        if ((type.size == 0) && !DeblockPiece.hasStep(p1, p0, q0, q1)) return;
        if (type == DeblockType.AV1_6) {
            p3 = p2;
            q3 = q2;
        }
        long[] columns = this.piece.rows;
        int changedColumns = this.piece.filter(p3, p2, p1, p0, q0, q1, q2, q3, type, limits);
        if (changedColumns == 0) return;
        if (changedColumns == DeblockPiece.NEEDS_OUTER_ROWS) {
            this.filterOuter(pixels, position, stride, type);
            return;
        }
        if (changedColumns == 3) {
            // These two didn't change, but they get stored too
            columns[P0 - 3] = p3;
            columns[Q0 + 3] = q3;
        }
        store(columns, changedColumns, pixels, position, stride);
    }

    /** The rest of {@link #filterPiece} for filters that need more columns. */
    private void filterOuter(byte[] pixels, int position, int stride, DeblockType type) {
        long[] columns = this.piece.rows;
        // First p7 to p4, then q4 to q7
        int upper = position - 8;
        for (int target = P0 - 7; target < DeblockKernels.ROWS; target += 12, upper += 12) {
            int lower = upper + (4 * stride);
            long a = ((int) INTS.get(pixels, upper) & SWAP_4) | ((long) (int) INTS.get(pixels, lower) << 32);
            long b = ((int) INTS.get(pixels, upper + stride) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + stride) << 32);
            long c = ((int) INTS.get(pixels, upper + (2 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (2 * stride)) << 32);
            long d = ((int) INTS.get(pixels, upper + (3 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (3 * stride)) << 32);
            long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
            swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
            swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
            swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
            columns[target] = a;
            columns[target + 1] = b;
            columns[target + 2] = c;
            columns[target + 3] = d;
        }
        int changedColumns = this.piece.filterOuter(type);
        if (changedColumns != 0) store(columns, changedColumns, pixels, position, stride);
    }

    /**
     * Stores the columns on both sides of the edge that a filter changed: 2, 3, 6 or 7. The columns next to them have to be valid too: p3 and q3 for 3 columns, and p7 and q7 for more. The code for
     * the most common case is intentionally a part of this method, so it's too large for inlining, see {@link DeblockPiece#filter}.
     */
    private static void store(long[] columns, int count, byte[] pixels, int position, int stride) {
        if (count == 3) {
            store8(columns, P0 - 3, pixels, position - 4, stride);
            return;
        }
        if (count > 3) {
            store8(columns, P0 - 7, pixels, position - 8, stride);
            store8(columns, Q0, pixels, position, stride);
            return;
        }
        long a = columns[P0 - 1];
        long b = columns[P0];
        long c = columns[Q0];
        long d = columns[Q0 + 1];
        long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
        swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
        swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
        swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
        int upper = position - 2;
        int lower = upper + (4 * stride);
        INTS.set(pixels, upper, (int) a);
        INTS.set(pixels, upper + stride, (int) b);
        INTS.set(pixels, upper + (2 * stride), (int) c);
        INTS.set(pixels, upper + (3 * stride), (int) d);
        INTS.set(pixels, lower, (int) (a >>> 32));
        INTS.set(pixels, lower + stride, (int) (b >>> 32));
        INTS.set(pixels, lower + (2 * stride), (int) (c >>> 32));
        INTS.set(pixels, lower + (3 * stride), (int) (d >>> 32));
    }

    /** Transposes 8 rows back into 8 columns with a height of 8 pixels. */
    private static void store8(long[] columns, int source, byte[] pixels, int position, int stride) {
        long a = columns[source];
        long b = columns[source + 1];
        long c = columns[source + 2];
        long d = columns[source + 3];
        long e = columns[source + 4];
        long f = columns[source + 5];
        long g = columns[source + 6];
        long h = columns[source + 7];
        long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
        swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
        swap = ((e >>> 8) ^ f) & SWAP_1; e ^= swap << 8; f ^= swap;
        swap = ((g >>> 8) ^ h) & SWAP_1; g ^= swap << 8; h ^= swap;
        swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
        swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
        swap = ((e >>> 16) ^ g) & SWAP_2; e ^= swap << 16; g ^= swap;
        swap = ((f >>> 16) ^ h) & SWAP_2; f ^= swap << 16; h ^= swap;
        int lower = position + (4 * stride);
        LONGS.set(pixels, position, (a & SWAP_4) | (e << 32));
        LONGS.set(pixels, position + stride, (b & SWAP_4) | (f << 32));
        LONGS.set(pixels, position + (2 * stride), (c & SWAP_4) | (g << 32));
        LONGS.set(pixels, position + (3 * stride), (d & SWAP_4) | (h << 32));
        LONGS.set(pixels, lower, (a >>> 32) | (e & ~SWAP_4));
        LONGS.set(pixels, lower + stride, (b >>> 32) | (f & ~SWAP_4));
        LONGS.set(pixels, lower + (2 * stride), (c >>> 32) | (g & ~SWAP_4));
        LONGS.set(pixels, lower + (3 * stride), (d >>> 32) | (h & ~SWAP_4));
    }

}
