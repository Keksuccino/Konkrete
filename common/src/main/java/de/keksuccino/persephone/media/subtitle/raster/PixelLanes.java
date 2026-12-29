package de.keksuccino.persephone.media.subtitle.raster;

/**
 * Calculations with 8 pixels at once, which are the 8 bytes of a long. Most of them work with every second pixel at a time, so that each one has 8 free bits above it.
 */
final class PixelLanes {

    /** The lower byte of all four 16-bit lanes. */
    static final long LOW_BYTES = 0x00FF00FF00FF00FFL;
    /** The value 1 in all four 16-bit lanes. */
    static final long ONE = 0x0001000100010001L;

    private PixelLanes() {
    }

    /**
     * The larger one of each pair of pixels.
     */
    static long max(long a, long b) {
        return maxOfLanes(a & LOW_BYTES, b & LOW_BYTES) | (maxOfLanes((a >>> 8) & LOW_BYTES, (b >>> 8) & LOW_BYTES) << 8);
    }

    /**
     * The sum of each pair of pixels, or 255 if it's larger.
     */
    static long add(long a, long b) {
        return addLanes(a & LOW_BYTES, b & LOW_BYTES) | (addLanes((a >>> 8) & LOW_BYTES, (b >>> 8) & LOW_BYTES) << 8);
    }

    private static long addLanes(long a, long b) {
        long sum = a + b;
        return (sum | (((sum >>> 8) & ONE) * 0xFFL)) & LOW_BYTES;
    }

    /**
     * {@code a - b / 2} for each pair of pixels, or 0 if a isn't larger than b.
     */
    static long subtractHalf(long a, long b) {
        return subtractHalfOfLanes(a & LOW_BYTES, b & LOW_BYTES) | (subtractHalfOfLanes((a >>> 8) & LOW_BYTES, (b >>> 8) & LOW_BYTES) << 8);
    }

    private static long subtractHalfOfLanes(long a, long b) {
        // Bit 8 of every lane is a reserve that never gets used up, so no lane borrows from the next one
        long reserved = a | (ONE << 8);
        long selection = (((reserved - b - ONE) >>> 8) & ONE) * 0xFFL;
        return (reserved - ((b >>> 1) & LOW_BYTES)) & selection;
    }

    /**
     * {@code pixel * factor / 64} for each pixel, rounded down.
     *
     * @param factor From 0 to 64.
     */
    static long scale(long pixels, int factor) {
        return ((((pixels & LOW_BYTES) * factor) >>> 6) & LOW_BYTES) | (((((pixels >>> 8) & LOW_BYTES) * factor) << 2) & ~LOW_BYTES);
    }

    /**
     * Multiplies each pair of pixels, where 255 counts as 1: {@code (a * b + 255) / 256}, rounded down.
     */
    static long multiply(long a, long b) {
        if (b == -1L) return a;
        if (a == -1L) return b;
        if ((a == 0L) || (b == 0L)) return 0L;
        long result = 0L;
        for (int shift = 0; shift < 64; shift += 8) result |= ((((a >>> shift) & 0xFFL) * ((b >>> shift) & 0xFFL) + 255L) >>> 8) << shift;
        return result;
    }

    private static long maxOfLanes(long a, long b) {
        // Bit 8 of a lane stays set if a isn't smaller than b. The multiplication turns it into a mask.
        long selection = ((((a | (ONE << 8)) - b) >>> 8) & ONE) * 0xFFL;
        return (a & selection) | (b & ~selection);
    }

}
