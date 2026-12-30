package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;

/**
 * The Kaiser window, a bell-shaped curve that fades a filter or a block of samples out at both ends. Its shape is a compromise: a larger one removes unwanted frequencies better, but the window gets
 * narrower.
 */
@ApiStatus.Internal
public final class KaiserWindow {

    private KaiserWindow() {
    }

    /**
     * Calculates one value of the window with nearly the full precision of a double. It's slow, so it's only made for creating tables.
     *
     * @param position From -1 for the start of the window to 1 for its end. Everything outside counts like the ends.
     * @param shape 0 or more. It's also called beta, or alpha if it's divided by pi.
     * @return 1 at the ends, and the largest value at the position 0. The usual definition divides all values by that one. This leaves it out, because the callers need another scale anyway.
     */
    public static double getValue(double position, double shape) {
        return getBessel(shape * Math.sqrt(Math.max(0.0D, 1.0D - (position * position))));
    }

    /**
     * The modified Bessel function of the first kind and order 0, as its power series.
     */
    private static double getBessel(double x) {
        double sum = 1.0D;
        double term = 1.0D;
        for (int i = 1; term > (sum * 1.0e-17D); i++) {
            term *= (x * x) / (4.0D * i * i);
            sum += term;
        }
        return sum;
    }

}
