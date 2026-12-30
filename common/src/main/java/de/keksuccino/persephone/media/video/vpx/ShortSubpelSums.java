package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The math of the filters for 10-bit video with four pixels at once, in the 16-bit lanes of a {@code long}. {@link ShortSubpelFilters} explains the formulas, with T and Q.<br><br>
 *
 * The pixels of the methods are p0 to p7 in there, so p3 has the four pixels at the whole-pixel position. All sums are linear. So it doesn't matter if a product or an intermediate sum of a lane is negative or too
 * large and takes something from the lane above it. Only the final sums have to fit.
 */
final class ShortSubpelSums {

    private static final long MAXIMUM = 1023 * ShortLanes.LANES;
    /** What's left of Q after the division by 4. */
    private static final long QUARTERS = 0x3FFF * ShortLanes.LANES;
    /** Makes every T positive. It's 512 after the shift. */
    private static final long BIAS = 0x4000 * ShortLanes.LANES;
    private static final long CLAMP_BIAS = ShortLanes.TOP_BITS - (512 * ShortLanes.LANES);

    private ShortSubpelSums() {
    }

    /**
     * Only the 2 coefficients in the middle. They are multiples of 8, and nothing needs clipping.
     *
     * @param c4 An eighth of the second one. The sum of both is 16 then.
     */
    static long taps2(long p3, long p4, int c4) {
        return (((p3 << 4) + ((p4 - p3) * c4) + (8 * ShortLanes.LANES)) >>> 4) & MAXIMUM;
    }

    /** Both halves of the filter are the same. */
    static long symmetric8(long p0, long p1, long p2, long p3, long p4, long p5, long p6, long p7, int c0, int c1, int r2, int r3, int k2, int k3, long rounding, long correction) {
        long inner = p3 + p4;
        long outer = p2 + p5;
        long q = ((p0 + p7) * c0) + ((p1 + p6) * c1) + (outer * r2) + (inner * r3) + rounding;
        return pixels((outer * k2) + (inner * k3) + ((q >>> 2) & QUARTERS) + correction);
    }

    /** The first and the last coefficient are -1, and k2 and k5 are 0. */
    static long unit8(long p0, long p1, long p2, long p3, long p4, long p5, long p6, long p7, int c1, int c2, int r3, int r4, int c5, int c6, int k3, int k4, long rounding, long correction) {
        long q = (p1 * c1) + (p2 * c2) + (p3 * r3) + (p4 * r4) + (p5 * c5) + (p6 * c6) + rounding - p0 - p7;
        return pixels((p3 * k3) + (p4 * k4) + ((q >>> 2) & QUARTERS) + correction);
    }

    /** All other filters. */
    static long taps8(long p0, long p1, long p2, long p3, long p4, long p5, long p6, long p7, int c0, int c1, int r2, int r3, int r4, int r5, int c6, int c7, int k2, int k3, int k4, int k5, long rounding, long correction) {
        long q = (p0 * c0) + (p1 * c1) + (p2 * r2) + (p3 * r3) + (p4 * r4) + (p5 * r5) + (p6 * c6) + (p7 * c7) + rounding;
        return pixels((p2 * k2) + (p3 * k3) + (p4 * k4) + (p5 * k5) + ((q >>> 2) & QUARTERS) + correction);
    }

    /**
     * Turns every T into a pixel. Clipping is rare. A negative T also changes the lane above it, but the lowest one of them always gets found.
     */
    private static long pixels(long t) {
        return ((t & ShortLanes.TOP_BITS) == 0L) ? ((t >>> 5) & MAXIMUM) : clip(t);
    }

    private static long clip(long t) {
        return ShortLanes.clamp((((t + BIAS) >>> 5) & (0x07FF * ShortLanes.LANES)) + CLAMP_BIAS, MAXIMUM);
    }

    /** (a + b + 1) >> 1 for four pixels with up to 12 bits. */
    static long average(long a, long b) {
        return ((a + b + ShortLanes.LANES) >>> 1) & (0x0FFF * ShortLanes.LANES);
    }

    /**
     * Writes four pixels.
     *
     * @param average If the target gets the average of its old pixels and the new ones, rounded up.
     */
    static void write(long pixels, byte[] target, int offset, boolean average) {
        ShortLanes.setRow(target, offset, average ? average(ShortLanes.getRow(target, offset), pixels) : pixels);
    }

}
