package de.keksuccino.persephone.media.video.vpx;

/**
 * Vertical filters for a strip of 10-bit video, the second step of {@link ShortSubpelPredictor}. They read the rows that {@link ShortSubpelRowFilter} wrote, with 4 pixels per long, and write finished pixels.
 */
final class ShortSubpelLaneFilter {

    private ShortSubpelLaneFilter() {
    }

    /** No filter, only writes the pixels. */
    static void store(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        for (int y = 0; y < height; y++) {
            ShortSubpelSums.write(rows[y], target, offset, average);
            offset += targetStride;
        }
    }

    static void taps2(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        int c4 = SubpelFilters.COEFFICIENTS[filter + 4] >> 3;
        for (int y = 0; y < height; y++) {
            ShortSubpelSums.write(ShortSubpelSums.taps2(rows[y], rows[y + 1], c4), target, offset, average);
            offset += targetStride;
        }
    }

    static void symmetric8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c0 = c[i], c1 = c[i + 1], r2 = c[i + 2], r3 = c[i + 3], k2 = c[k], k3 = c[k + 1];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            ShortSubpelSums.write(ShortSubpelSums.symmetric8(rows[y], rows[y + 1], rows[y + 2], rows[y + 3], rows[y + 4], rows[y + 5], rows[y + 6], rows[y + 7], c0, c1, r2, r3, k2, k3, rounding, correction), target, offset, average);
            offset += targetStride;
        }
    }

    static void unit8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c1 = c[i + 1], c2 = c[i + 2], r3 = c[i + 3], r4 = c[i + 4], c5 = c[i + 5], c6 = c[i + 6], k3 = c[k + 1], k4 = c[k + 2];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            ShortSubpelSums.write(ShortSubpelSums.unit8(rows[y], rows[y + 1], rows[y + 2], rows[y + 3], rows[y + 4], rows[y + 5], rows[y + 6], rows[y + 7], c1, c2, r3, r4, c5, c6, k3, k4, rounding, correction), target, offset, average);
            offset += targetStride;
        }
    }

    static void taps8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c0 = c[i], c1 = c[i + 1], r2 = c[i + 2], r3 = c[i + 3], r4 = c[i + 4], r5 = c[i + 5], c6 = c[i + 6], c7 = c[i + 7], k2 = c[k], k3 = c[k + 1], k4 = c[k + 2], k5 = c[k + 3];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            ShortSubpelSums.write(ShortSubpelSums.taps8(rows[y], rows[y + 1], rows[y + 2], rows[y + 3], rows[y + 4], rows[y + 5], rows[y + 6], rows[y + 7], c0, c1, r2, r3, r4, r5, c6, c7, k2, k3, k4, k5, rounding, correction), target, offset, average);
            offset += targetStride;
        }
    }

}
