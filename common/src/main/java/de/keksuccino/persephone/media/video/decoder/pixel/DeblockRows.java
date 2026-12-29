package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * The deblocking filters of all codecs for horizontal edges. Loads and stores the pixels around the edges, {@link DeblockPiece} filters them. One object per thread.
 */
public final class DeblockRows {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    private final DeblockPiece piece = new DeblockPiece();

    /**
     * Filters neighbor pieces of an edge with 8 pixels each.
     *
     * @param position Index of the first pixel below the edge.
     * @param count Number of pieces.
     */
    public void filter(byte @NotNull [] pixels, int position, int stride, int count, @NotNull DeblockType type, @NotNull DeblockLimits limits) {
        for (int i = 0; i < count; i++, position += 8) {
            this.filterPiece(pixels, position, stride, type, limits);
        }
    }

    /**
     * Filters a single piece. This method and the next one intentionally contain all loads and stores, so they are too large for inlining, see {@link DeblockPiece#filter}. As a part of the loop,
     * HotSpot would try to keep the positions of all rows in registers.
     */
    private void filterPiece(byte[] pixels, int position, int stride, DeblockType type, DeblockLimits limits) {
        long p1 = (long) LONGS.get(pixels, position - (2 * stride));
        long p0 = (long) LONGS.get(pixels, position - stride);
        long q0 = (long) LONGS.get(pixels, position);
        long q1 = (long) LONGS.get(pixels, position + stride);
        if ((type.size == 0) && !DeblockPiece.hasStep(p1, p0, q0, q1)) return;
        long[] rows = this.piece.rows;
        int changedRows;
        if (type == DeblockType.AV1_4) {
            changedRows = this.piece.filter4(p1, p0, q0, q1, limits);
        } else {
            long p2 = (long) LONGS.get(pixels, position - (3 * stride));
            long q2 = (long) LONGS.get(pixels, position + (2 * stride));
            long p3 = (type == DeblockType.AV1_6) ? p2 : (long) LONGS.get(pixels, position - (4 * stride));
            long q3 = (type == DeblockType.AV1_6) ? q2 : (long) LONGS.get(pixels, position + (3 * stride));
            changedRows = this.piece.filter(p3, p2, p1, p0, q0, q1, q2, q3, type, limits);
        }
        if (changedRows == 0) return;
        if (changedRows == DeblockPiece.NEEDS_OUTER_ROWS) {
            this.filterOuter(pixels, position, stride, type);
            return;
        }
        LONGS.set(pixels, position - (2 * stride), rows[P0 - 1]);
        LONGS.set(pixels, position - stride, rows[P0]);
        LONGS.set(pixels, position, rows[Q0]);
        LONGS.set(pixels, position + stride, rows[Q0 + 1]);
        if (changedRows == 2) return;
        LONGS.set(pixels, position - (3 * stride), rows[P0 - 2]);
        LONGS.set(pixels, position + (2 * stride), rows[Q0 + 2]);
    }

    /** The rest of {@link #filterPiece} for filters that need more rows. */
    private void filterOuter(byte[] pixels, int position, int stride, DeblockType type) {
        long[] rows = this.piece.rows;
        rows[P0 - 6] = (long) LONGS.get(pixels, position - (7 * stride));
        rows[P0 - 5] = (long) LONGS.get(pixels, position - (6 * stride));
        rows[P0 - 4] = (long) LONGS.get(pixels, position - (5 * stride));
        rows[Q0 + 4] = (long) LONGS.get(pixels, position + (4 * stride));
        rows[Q0 + 5] = (long) LONGS.get(pixels, position + (5 * stride));
        rows[Q0 + 6] = (long) LONGS.get(pixels, position + (6 * stride));
        if (type != DeblockType.AV1_14) {
            rows[P0 - 7] = (long) LONGS.get(pixels, position - (8 * stride));
            rows[Q0 + 7] = (long) LONGS.get(pixels, position + (7 * stride));
        }
        int changedRows = this.piece.filterOuter(type);
        if (changedRows == 0) return;
        LONGS.set(pixels, position - (3 * stride), rows[P0 - 2]);
        LONGS.set(pixels, position - (2 * stride), rows[P0 - 1]);
        LONGS.set(pixels, position - stride, rows[P0]);
        LONGS.set(pixels, position, rows[Q0]);
        LONGS.set(pixels, position + stride, rows[Q0 + 1]);
        LONGS.set(pixels, position + (2 * stride), rows[Q0 + 2]);
        if (changedRows == 3) return;
        LONGS.set(pixels, position - (6 * stride), rows[P0 - 5]);
        LONGS.set(pixels, position - (5 * stride), rows[P0 - 4]);
        LONGS.set(pixels, position - (4 * stride), rows[P0 - 3]);
        LONGS.set(pixels, position + (3 * stride), rows[Q0 + 3]);
        LONGS.set(pixels, position + (4 * stride), rows[Q0 + 4]);
        LONGS.set(pixels, position + (5 * stride), rows[Q0 + 5]);
        if (changedRows == 6) return;
        LONGS.set(pixels, position - (7 * stride), rows[P0 - 6]);
        LONGS.set(pixels, position + (6 * stride), rows[Q0 + 6]);
    }

}
