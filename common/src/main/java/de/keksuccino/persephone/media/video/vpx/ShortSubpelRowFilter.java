package de.keksuccino.persephone.media.video.vpx;

import static de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes.getRow;

/**
 * Horizontal filters for 10-bit video, the first step of {@link ShortSubpelPredictor}. They process a strip, which is a column of 4 pixels from the top to the bottom of a block, or two strips next to each other if
 * {@code second} isn't NULL. The output has one long with finished pixels per row.
 */
final class ShortSubpelRowFilter {

    private ShortSubpelRowFilter() {
    }

    /** No filter, only loads the pixels. */
    static void load(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        for (int y = 0; y < height; y++) {
            rows[y] = getRow(source, position);
            if (second != null) second[y] = getRow(source, position + 8);
            position += stride;
        }
    }

    static void taps2(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        int c4 = SubpelFilters.COEFFICIENTS[filter + 4] >> 3;
        for (int y = 0; y < height; y++) {
            rows[y] = ShortSubpelSums.taps2(getRow(source, position), getRow(source, position + 2), c4);
            if (second != null) second[y] = ShortSubpelSums.taps2(getRow(source, position + 8), getRow(source, position + 10), c4);
            position += stride;
        }
    }

    static void symmetric8(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c0 = c[i], c1 = c[i + 1], r2 = c[i + 2], r3 = c[i + 3], k2 = c[k], k3 = c[k + 1];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            rows[y] = symmetric8(source, position, c0, c1, r2, r3, k2, k3, rounding, correction);
            if (second != null) second[y] = symmetric8(source, position + 8, c0, c1, r2, r3, k2, k3, rounding, correction);
            position += stride;
        }
    }

    private static long symmetric8(byte[] source, int position, int c0, int c1, int r2, int r3, int k2, int k3, long rounding, long correction) {
        return ShortSubpelSums.symmetric8(getRow(source, position - 6), getRow(source, position - 4), getRow(source, position - 2), getRow(source, position), getRow(source, position + 2), getRow(source, position + 4), getRow(source, position + 6), getRow(source, position + 8), c0, c1, r2, r3, k2, k3, rounding, correction);
    }

    static void unit8(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c1 = c[i + 1], c2 = c[i + 2], r3 = c[i + 3], r4 = c[i + 4], c5 = c[i + 5], c6 = c[i + 6], k3 = c[k + 1], k4 = c[k + 2];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            rows[y] = unit8(source, position, c1, c2, r3, r4, c5, c6, k3, k4, rounding, correction);
            if (second != null) second[y] = unit8(source, position + 8, c1, c2, r3, r4, c5, c6, k3, k4, rounding, correction);
            position += stride;
        }
    }

    private static long unit8(byte[] source, int position, int c1, int c2, int r3, int r4, int c5, int c6, int k3, int k4, long rounding, long correction) {
        return ShortSubpelSums.unit8(getRow(source, position - 6), getRow(source, position - 4), getRow(source, position - 2), getRow(source, position), getRow(source, position + 2), getRow(source, position + 4), getRow(source, position + 6), getRow(source, position + 8), c1, c2, r3, r4, c5, c6, k3, k4, rounding, correction);
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = ShortSubpelFilters.COEFFICIENTS;
        int i = ShortSubpelFilters.index(filter);
        int k = i + ShortSubpelFilters.MULTIPLES;
        int c0 = c[i], c1 = c[i + 1], r2 = c[i + 2], r3 = c[i + 3], r4 = c[i + 4], r5 = c[i + 5], c6 = c[i + 6], c7 = c[i + 7], k2 = c[k], k3 = c[k + 1], k4 = c[k + 2], k5 = c[k + 3];
        long rounding = ShortSubpelFilters.rounding(filter);
        long correction = ShortSubpelFilters.correction(filter);
        for (int y = 0; y < height; y++) {
            rows[y] = taps8(source, position, c0, c1, r2, r3, r4, r5, c6, c7, k2, k3, k4, k5, rounding, correction);
            if (second != null) second[y] = taps8(source, position + 8, c0, c1, r2, r3, r4, r5, c6, c7, k2, k3, k4, k5, rounding, correction);
            position += stride;
        }
    }

    private static long taps8(byte[] source, int position, int c0, int c1, int r2, int r3, int r4, int r5, int c6, int c7, int k2, int k3, int k4, int k5, long rounding, long correction) {
        return ShortSubpelSums.taps8(getRow(source, position - 6), getRow(source, position - 4), getRow(source, position - 2), getRow(source, position), getRow(source, position + 2), getRow(source, position + 4), getRow(source, position + 6), getRow(source, position + 8), c0, c1, r2, r3, r4, r5, c6, c7, k2, k3, k4, k5, rounding, correction);
    }

}
