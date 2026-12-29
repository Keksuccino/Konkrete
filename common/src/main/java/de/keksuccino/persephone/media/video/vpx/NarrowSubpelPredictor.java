package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

/**
 * The part of {@link SubpelPredictor} for blocks with a width of 4 pixels. All pixels of a row fit into the lanes of a single long here, so everything needs half of the multiplications.
 * One object per thread, because it has scratch memory.
 */
final class NarrowSubpelPredictor {

    private static final long ROUNDING = SubpelSums.ROUNDING;

    /** The output of the horizontal filter, one long per row: the 4 pixels in their normal order, in lanes of 16 bits. */
    private final long[] rows = new long[64 + 7];

    /**
     * Predicts a block. The other parameters are the ones of {@link SubpelPredictor#predict}.
     *
     * @param x Index of the horizontal filter, see {@link SubpelFilters#index(int, int)}.
     * @param y Index of the vertical filter.
     */
    void predict(byte[] source, int position, int stride, int x, int y, int height, byte[] target, int offset, int targetStride, boolean average) {
        int kindY = SubpelFilters.kind(y);
        // The vertical filters have 6 or 8 coefficients. This is how many of them belong to rows in front of the current one.
        int lead = (kindY == SubpelFilters.NONE) ? 0 : Math.max(2, SubpelFilters.lead(kindY));
        int count = (lead == 0) ? height : (height + (2 * lead) + 1);
        position -= lead * stride;
        if (SubpelFilters.kind(x) == SubpelFilters.NONE) {
            loadRows(source, position, stride, count, this.rows);
        } else if (SubpelFilters.isPackable(x)) {
            filterRowsPacked(source, position, stride, count, x, this.rows);
        } else {
            filterRows(source, position, stride, count, x, this.rows);
        }
        switch (lead) {
            case 0 -> storeRows(this.rows, height, target, offset, targetStride, average);
            case 2 -> filterColumns6(this.rows, height, y, target, offset, targetStride, average);
            default -> filterColumns8(this.rows, height, y, target, offset, targetStride, average);
        }
    }

    private static void loadRows(byte[] source, int position, int stride, int height, long[] rows) {
        for (int y = 0; y < height; y++) {
            rows[y] = IntraLanes.spread(IntraLanes.getInt(source, position));
            position += stride;
        }
    }

    /**
     * Works like {@link SubpelRowFilter#packed}, but the pixels are in their normal order. So the filter gets split into its first and its last 4 coefficients.
     */
    private static void filterRowsPacked(byte[] source, int position, int stride, int height, int filter, long[] rows) {
        long c0 = SubpelFilters.PACKED_HALVES[filter >> 2];
        long c1 = SubpelFilters.PACKED_HALVES[(filter >> 2) + 1];
        for (int y = 0; y < height; y++) {
            long pixels = IntraLanes.getLong(source, position - 4);
            long x0 = IntraLanes.spread((int) pixels);
            long x1 = IntraLanes.spread((int) (pixels >>> 32));
            long x2 = IntraLanes.spread(IntraLanes.getInt(source, position + 4));
            rows[y] = finish(SubpelRowFilter.high(x0, c0, x0 * c0) + (x1 * c0) + SubpelRowFilter.high(x1, c1, x1 * c1) + (x2 * c1) + ROUNDING);
            position += stride;
        }
    }

    private static void filterRows(byte[] source, int position, int stride, int height, int filter, long[] rows) {
        for (int y = 0; y < height; y++) {
            long sums = ROUNDING;
            for (int i = 0; i < 8; i++) sums += IntraLanes.spread(IntraLanes.getInt(source, position - 3 + i)) * SubpelFilters.COEFFICIENTS[filter + i];
            rows[y] = finish(sums);
            position += stride;
        }
    }

    private static void storeRows(long[] rows, int height, byte[] target, int offset, int targetStride, boolean average) {
        for (int y = 0; y < height; y++) {
            write(rows[y], target, offset, average);
            offset += targetStride;
        }
    }

    private static void filterColumns6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6];
        for (int y = 0; y < height; y++) {
            write(finish((rows[y] * w1) + (rows[y + 1] * w2) + (rows[y + 2] * w3) + (rows[y + 3] * w4) + (rows[y + 4] * w5) + (rows[y + 5] * w6) + ROUNDING), target, offset, average);
            offset += targetStride;
        }
    }

    private static void filterColumns8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        for (int y = 0; y < height; y++) {
            write(finish((rows[y] * w0) + (rows[y + 1] * w1) + (rows[y + 2] * w2) + (rows[y + 3] * w3) + (rows[y + 4] * w4) + (rows[y + 5] * w5) + (rows[y + 6] * w6) + (rows[y + 7] * w7) + ROUNDING), target, offset, average);
            offset += targetStride;
        }
    }

    private static long finish(long sums) {
        return SubpelSums.pixels(sums, SubpelSums.isInside(sums, sums));
    }

    private static void write(long lanes, byte[] target, int offset, boolean average) {
        int pixels = IntraLanes.pack(lanes);
        IntraLanes.setInt(target, offset, average ? (int) IntraLanes.average2(IntraLanes.getInt(target, offset), pixels) : pixels);
    }

}
