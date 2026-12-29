package de.keksuccino.persephone.media.video.vpx;

/**
 * Vertical filters for a strip, the second step of {@link SubpelPredictor}. They read the rows that {@link SubpelRowFilter} wrote, which already have the even and the odd pixels in separate
 * longs, and write finished pixels.<br><br>
 *
 * The JIT compiler moves the bounds checks of all array accesses of a row in front of the loop, because every index is two times the row number plus a constant.
 */
final class SubpelLaneFilter {

    private static final long ROUNDING = SubpelSums.ROUNDING;

    private SubpelLaneFilter() {
    }

    /**
     * Turns the sums of 8 pixels into pixels and writes them.
     */
    private static void write(long even, long odd, byte[] target, int offset, boolean average) {
        boolean inside = SubpelSums.isInside(even, odd);
        SubpelSums.write(SubpelSums.pixels(even, inside) | (SubpelSums.pixels(odd, inside) << 8), target, offset, average);
    }

    /**
     * No filter, only joins the pixels.
     */
    static void join(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        for (int y = 0; y < height; y++) {
            SubpelSums.write(rows[2 * y] | (rows[(2 * y) + 1] << 8), target, offset, average);
            offset += targetStride;
        }
    }

    static void taps2(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        int w4 = SubpelFilters.COEFFICIENTS[filter + 4];
        for (int y = 0; y < height; y++) {
            write(taps2(rows, 2 * y, w4), taps2(rows, (2 * y) + 1, w4), target, offset, average);
            offset += targetStride;
        }
    }

    private static long taps2(long[] rows, int row, int w4) {
        // The sum of both coefficients is 128
        return (rows[row] << 7) + ((rows[row + 2] - rows[row]) * w4) + ROUNDING;
    }

    static void taps4(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            write(taps4(rows, 2 * y, w2, w3, w4, w5), taps4(rows, (2 * y) + 1, w2, w3, w4, w5), target, offset, average);
            offset += targetStride;
        }
    }

    private static long taps4(long[] rows, int row, int w2, int w3, int w4, int w5) {
        return (rows[row] * w2) + (rows[row + 2] * w3) + (rows[row + 4] * w4) + (rows[row + 6] * w5) + ROUNDING;
    }

    static void taps6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6];
        for (int y = 0; y < height; y++) {
            write(taps6(rows, 2 * y, w1, w2, w3, w4, w5, w6), taps6(rows, (2 * y) + 1, w1, w2, w3, w4, w5, w6), target, offset, average);
            offset += targetStride;
        }
    }

    private static long taps6(long[] rows, int row, int w1, int w2, int w3, int w4, int w5, int w6) {
        return (rows[row] * w1) + (rows[row + 2] * w2) + (rows[row + 4] * w3) + (rows[row + 6] * w4) + (rows[row + 8] * w5) + (rows[row + 10] * w6) + ROUNDING;
    }

    static void symmetric8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        for (int y = 0; y < height; y++) {
            write(symmetric8(rows, 2 * y, w0, w1, w2, w3), symmetric8(rows, (2 * y) + 1, w0, w1, w2, w3), target, offset, average);
            offset += targetStride;
        }
    }

    private static long symmetric8(long[] rows, int row, int w0, int w1, int w2, int w3) {
        return ((rows[row] + rows[row + 14]) * w0) + ((rows[row + 2] + rows[row + 12]) * w1) + ((rows[row + 4] + rows[row + 10]) * w2) + ((rows[row + 6] + rows[row + 8]) * w3) + ROUNDING;
    }

    static void unit8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6];
        for (int y = 0; y < height; y++) {
            write(unit8(rows, 2 * y, w1, w2, w3, w4, w5, w6), unit8(rows, (2 * y) + 1, w1, w2, w3, w4, w5, w6), target, offset, average);
            offset += targetStride;
        }
    }

    private static long unit8(long[] rows, int row, int w1, int w2, int w3, int w4, int w5, int w6) {
        return (rows[row + 2] * w1) + (rows[row + 4] * w2) + (rows[row + 6] * w3) + (rows[row + 8] * w4) + (rows[row + 10] * w5) + (rows[row + 12] * w6) + ROUNDING - rows[row] - rows[row + 14];
    }

    static void taps8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, boolean average) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        for (int y = 0; y < height; y++) {
            write(taps8(rows, 2 * y, w0, w1, w2, w3, w4, w5, w6, w7), taps8(rows, (2 * y) + 1, w0, w1, w2, w3, w4, w5, w6, w7), target, offset, average);
            offset += targetStride;
        }
    }

    private static long taps8(long[] rows, int row, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7) {
        return (rows[row] * w0) + (rows[row + 2] * w1) + (rows[row + 4] * w2) + (rows[row + 6] * w3) + (rows[row + 8] * w4) + (rows[row + 10] * w5) + (rows[row + 12] * w6) + (rows[row + 14] * w7) + ROUNDING;
    }

}
