package de.keksuccino.persephone.media.video.decoder.color;

/**
 * Screens show 8 bits per color channel. Rounding values with more bits to them leaves visible steps in skies and other soft gradients. So every pixel rounds a bit differently: instead of adding 0.5 and cutting off
 * everything behind the point, a value from 0 to 1 gets added that depends on the position of the pixel. The average of neighboring pixels is right then, and nobody sees single steps. Values that fit into 8 bits stay
 * exactly the same.<br><br>
 *
 * The pattern is {@code fract(x * STEP_X + y * STEP_Y)}, with the numbers of the R2 sequence of Martin Roberts, which spreads points very evenly. It's always the same, so nothing flickers. {@code video.fsh} calculates it too.
 */
final class Dithering {

    /** Bits behind the point. */
    static final int FRACTION_BITS = 32;
    // 0.7548776662466927 and 0.5698402909980532, as 32-bit numbers. Everything in front of the point just overflows
    static final int STEP_X = (int) 3242174889L;
    static final int STEP_Y = (int) 2447445414L;

    private Dithering() {
    }

    /**
     * The value for the first pixel of a row. Every pixel is {@link #STEP_X} larger than the one on its left. Use the result as unsigned number.
     */
    static int getRowStart(int y) {
        // The shader knows the centers of the pixels, not their edges
        return (STEP_X >>> 1) + (STEP_Y >>> 1) + (y * STEP_Y);
    }

}
