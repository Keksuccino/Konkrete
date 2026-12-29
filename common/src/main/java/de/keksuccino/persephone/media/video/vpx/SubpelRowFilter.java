package de.keksuccino.persephone.media.video.vpx;

import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * Horizontal filters, the first step of {@link SubpelPredictor}. They process a strip, which is a column of 8 pixels from the top to the bottom of a block, or two strips next to each other if
 * {@code second} isn't NULL.<br><br>
 *
 * The output of a strip has two longs per row: the even pixels and the odd pixels in lanes of 16 bits, see {@link SubpelSums}. That way, the vertical filters don't have to split them again.
 */
final class SubpelRowFilter {

    private static final long BYTES = SubpelSums.BYTES;
    private static final long ROUNDING = SubpelSums.ROUNDING;

    private SubpelRowFilter() {
    }

    /**
     * The even pixels of the 8 pixels at a position. The odd ones are the even pixels at the next position. The sums of both need nearly the same longs, and the JIT compiler only loads them once.
     */
    private static long even(byte[] source, int position) {
        return (long) LONGS.get(source, position) & BYTES;
    }

    /**
     * Turns the sums of 8 pixels into pixels and writes them.
     */
    private static void write(long even, long odd, long[] lanes, int row) {
        boolean inside = SubpelSums.isInside(even, odd);
        lanes[row] = SubpelSums.pixels(even, inside);
        lanes[row + 1] = SubpelSums.pixels(odd, inside);
    }

    /**
     * No filter, only splits the pixels into lanes.
     */
    static void split(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second) {
        for (int y = 0; y < height; y++) {
            long pixels = (long) LONGS.get(source, position);
            lanes[2 * y] = pixels & BYTES;
            lanes[(2 * y) + 1] = (pixels >>> 8) & BYTES;
            if (second != null) {
                pixels = (long) LONGS.get(source, position + 8);
                second[2 * y] = pixels & BYTES;
                second[(2 * y) + 1] = (pixels >>> 8) & BYTES;
            }
            position += stride;
        }
    }

    static void taps2(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second) {
        int w4 = SubpelFilters.COEFFICIENTS[filter + 4];
        for (int y = 0; y < height; y++) {
            write(taps2(source, position, w4), taps2(source, position + 1, w4), lanes, 2 * y);
            if (second != null) write(taps2(source, position + 8, w4), taps2(source, position + 9, w4), second, 2 * y);
            position += stride;
        }
    }

    private static long taps2(byte[] source, int position, int w4) {
        long pixels = even(source, position);
        // The sum of both coefficients is 128
        return (pixels << 7) + ((even(source, position + 1) - pixels) * w4) + ROUNDING;
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            write(taps4(source, position, w2, w3, w4, w5), taps4(source, position + 1, w2, w3, w4, w5), lanes, 2 * y);
            if (second != null) write(taps4(source, position + 8, w2, w3, w4, w5), taps4(source, position + 9, w2, w3, w4, w5), second, 2 * y);
            position += stride;
        }
    }

    private static long taps4(byte[] source, int position, int w2, int w3, int w4, int w5) {
        return (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5) + ROUNDING;
    }

    /**
     * Filters with 8 coefficients, or 6, where the other two are 0. A single multiplication does the work of four here.<br><br>
     *
     * The product of four pixels and four coefficients in 16-bit lanes has 128 bits and 7 lanes. Lane {@code n} is the sum of all pixels {@code i} multiplied with the coefficients {@code n - i}.
     * If the pixels continue in a second long, its product continues at lane 4 of the first one. So the higher half of the first product plus the lower half of the second one are four
     * complete sums of the pixels multiplied with 4 of the 8 coefficients (see {@link SubpelFilters#PACKED} for their order). The even and the odd pixels of 8 pixels need two of these sums each,
     * one with the even and one with the odd coefficients.<br><br>
     *
     * The sums can be negative. If the lower half of a product is negative as a whole, the higher half is too small by 1, because it gets rounded down. The top bit of the lower half shows that,
     * as long as its highest lane stays below 32768. That's the case if the positive ones of the 4 coefficients don't add up to more than 128, see {@link SubpelFilters#isPackable(int)}.
     */
    static void packed(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second) {
        long c0 = SubpelFilters.PACKED[filter >> 2];
        long c1 = SubpelFilters.PACKED[(filter >> 2) + 1];
        for (int y = 0; y < height; y++) {
            // The first sum starts with the pixel at position - 3. It has to be in the second lane, so everything starts 2 pixels before it. With x as the pixels at an even distance from there
            // and y as the ones at an odd distance, the sums of the even pixels are x * c0 + y * c1, and the sums of the odd pixels are y * c0 + (x, but 2 pixels further) * c1.
            long pixels = (long) LONGS.get(source, position - 5);
            long x0 = pixels & BYTES;
            long x1 = (pixels >>> 8) & BYTES;
            long x2 = even(source, position - 3);
            long even = high(x0, c0, x0 * c0) + high(x1, c1, x1 * c1) + ROUNDING;
            long odd = high(x1, c0, x1 * c0) + high(x2, c1, x2 * c1) + ROUNDING;
            pixels = (long) LONGS.get(source, position + 3);
            x0 = pixels & BYTES;
            x1 = (pixels >>> 8) & BYTES;
            x2 = even(source, position + 5);
            long low0 = x0 * c0;
            long low1 = x1 * c1;
            long low2 = x1 * c0;
            long low3 = x2 * c1;
            write(even + low0 + low1, odd + low2 + low3, lanes, 2 * y);
            if (second != null) {
                even = high(x0, c0, low0) + high(x1, c1, low1) + ROUNDING;
                odd = high(x1, c0, low2) + high(x2, c1, low3) + ROUNDING;
                pixels = (long) LONGS.get(source, position + 11);
                x0 = pixels & BYTES;
                x1 = (pixels >>> 8) & BYTES;
                x2 = even(source, position + 13);
                write(even + (x0 * c0) + (x1 * c1), odd + (x1 * c0) + (x2 * c1), second, 2 * y);
            }
            position += stride;
        }
    }

    /**
     * The higher half of a product.
     *
     * @param low The lower half.
     */
    static long high(long pixels, long coefficients, long low) {
        return Math.multiplyHigh(pixels, coefficients) + (low >>> 63);
    }

    /**
     * All other filters.
     */
    static void taps8(byte[] source, int position, int stride, int height, int filter, long[] lanes, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        for (int y = 0; y < height; y++) {
            write(taps8(source, position, w0, w1, w2, w3, w4, w5, w6, w7), taps8(source, position + 1, w0, w1, w2, w3, w4, w5, w6, w7), lanes, 2 * y);
            if (second != null) write(taps8(source, position + 8, w0, w1, w2, w3, w4, w5, w6, w7), taps8(source, position + 9, w0, w1, w2, w3, w4, w5, w6, w7), second, 2 * y);
            position += stride;
        }
    }

    private static long taps8(byte[] source, int position, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7) {
        return (even(source, position - 3) * w0) + (even(source, position - 2) * w1) + (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5) + (even(source, position + 3) * w6) + (even(source, position + 4) * w7) + ROUNDING;
    }

}
