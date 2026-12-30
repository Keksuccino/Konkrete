package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The math that adds the output of inverse transforms to pixels with 10 to 12 bits, for 4 pixels at once. {@link ResidualLanes} does it for pixels with one byte.<br><br>
 *
 * The transforms work with two 32-bit values in one {@code long}, see {@link Lanes}. If one of these has the residual of the pixels 0 and 2, and another one the pixels 1 and 3, they become the four
 * lanes of {@link ShortLanes} without any shuffling:
 * <pre>{@code
 * long bias = ShortResidualLanes.bias(shift);
 * long residual = ShortResidualLanes.pack(pixels02, pixels13, bias, shift);
 * pixels = ShortResidualLanes.add(residual, pixels, maximum);
 * }</pre>
 * This works for every valid video. After the shift, the residual has to be between -32768 and 28672. Everything else gives wrong pixels, but does nothing bad.
 */
public final class ShortResidualLanes {

    private ShortResidualLanes() {
    }

    /**
     * What {@link #pack} needs for its rounding.
     *
     * @param shift How many bits the residual gets shifted to the right at the end of the transform, at least 1.
     */
    public static long bias(int shift) {
        return ((0x8000L << shift) + (1L << (shift - 1))) * Lanes.ONE;
    }

    /**
     * Rounds and shifts four residuals, and puts them into lanes with a bias of {@link ShortLanes#TOP_BITS}.
     *
     * @param even The pixels 0 and 2.
     * @param odd The pixels 1 and 3.
     * @param bias The result of {@link #bias}.
     */
    public static long pack(long even, long odd, long bias, int shift) {
        return (((even + bias) >>> shift) & ShortLanes.EVEN_LANES) | ((((odd + bias) >>> shift) & ShortLanes.EVEN_LANES) << 16);
    }

    /**
     * Adds a residual to four pixels and clips the results.
     *
     * @param residual The result of {@link #pack}.
     * @param maximum The highest value of a pixel in every lane.
     */
    public static long add(long residual, long pixels, long maximum) {
        return ShortLanes.clampRarely(residual + pixels, maximum);
    }

}
