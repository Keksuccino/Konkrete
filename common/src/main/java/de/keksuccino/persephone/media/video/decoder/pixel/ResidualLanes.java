package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The math that adds the output of inverse transforms to pixels, for 4 pixels at once in the 16-bit lanes of a long. 8 pixels get split into two longs, one with the even and one with the odd
 * pixels, because that needs no shuffling.<br><br>
 *
 * The residual isn't shifted yet, and Round2(residual, shift) + pixel is the same as (residual + round + (pixel << shift)) >> shift. The methods calculate that sum before the shift. If the
 * results of all lanes are 0 to 255, it only has 8 + shift bits. All other sums have at least one of the bits above. They can disturb the lanes above them, but the lowest one of them always
 * gets found.<br><br>
 *
 * Every shift has to be a constant from 1 to 6. The methods always get inlined, so the JIT compiler turns everything that depends on it into constants too.
 */
public final class ResidualLanes {

    private static final long LANES = 0x0001000100010001L;
    private static final long PIXELS = 0xFF * LANES;
    private static final long TOP_BITS = 0x8000 * LANES;

    private ResidualLanes() {
    }

    /**
     * The sums of the even pixels.
     *
     * @param residual Values with 16 bits. A negative one takes 1 from the lane above it.
     * @param pixels 8 pixels.
     */
    public static long addEven(long residual, long pixels, int shift) {
        return residual + ((1L << (shift - 1)) * LANES) + ((pixels << shift) & (PIXELS << shift));
    }

    /**
     * The sums of the odd pixels.
     */
    public static long addOdd(long residual, long pixels, int shift) {
        return residual + ((1L << (shift - 1)) * LANES) + ((pixels >>> (8 - shift)) & (PIXELS << shift));
    }

    /**
     * If any of the sums isn't the one of a pixel from 0 to 255. Several sums can be checked at once by combining their bits with or.
     */
    public static boolean isOutside(long sums, int shift) {
        return (sums & (((0xFF00L << shift) & 0xFFFFL) * LANES)) != 0L;
    }

    /**
     * Turns the sums of even and odd pixels into 8 pixels.
     */
    public static long pack(long even, long odd, int shift) {
        return ((even >>> shift) & PIXELS) | ((odd << (8 - shift)) & ~PIXELS);
    }

    /**
     * Calculates 8 pixels and clamps them to 0 to 255.
     */
    public static long addClamped(long evenResidual, long oddResidual, long pixels, int shift) {
        return addClamped(evenResidual, pixels & PIXELS, shift) | (addClamped(oddResidual, (pixels >>> 8) & PIXELS, shift) << 8);
    }

    /**
     * Calculates 4 pixels, which are in the lanes of a long, and clamps them to 0 to 255.
     */
    public static long addClamped(long residual, long pixels, int shift) {
        // All lanes are positive with the bias. The largest values have no space for the rounding, so the last bit that gets shifted out is added afterwards.
        long biased = residual + TOP_BITS;
        long rounded = ((biased >>> shift) & ((0xFFFFL >>> shift) * LANES)) + ((biased >>> (shift - 1)) & LANES);
        // The bias is smaller after the shift, this makes it 0x8000 again
        long lanes = rounded + ((0x8000L - (0x8000L >>> shift)) * LANES) + pixels;
        // The masks have 15 bits for every lane that has its top bit set. The first one removes negative values and the bias.
        long positive = lanes & TOP_BITS;
        lanes &= positive - (positive >>> 15);
        // Reaches the top bit for everything above 255. Those lanes get all lower bits set, and only 8 of them are kept.
        long above = (lanes + (0x7F00 * LANES)) & TOP_BITS;
        return (lanes | (above - (above >>> 15))) & PIXELS;
    }

}
