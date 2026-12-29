package de.keksuccino.persephone.media.subtitle.font.hinting;

/**
 * Calculations with fixed-point numbers. All of them round to the nearest number, and halves away from 0.
 */
final class FixedMath {

    /** The number 1 with 14 bits behind the point, the format of vectors. */
    static final int ONE_14 = 0x4000;

    private FixedMath() {
    }

    /**
     * Multiplies with a number that has 16 bits behind the point.
     */
    static int multiply16(int value, int factor) {
        long product = (long) value * factor;
        return (int) (product + 0x8000L + (product >> 63) >> 16);
    }

    /**
     * Multiplies with a number that has 14 bits behind the point.
     */
    static int multiply14(int value, int factor) {
        return dot14(value, 0, factor, 0);
    }

    /**
     * How long a distance is along a direction (the dot product of both).
     *
     * @param x The distance, together with Y. The result has the same unit.
     * @param unitX The direction, together with its Y. It has a length of 1, with 14 bits behind the point.
     */
    static int dot14(int x, int y, int unitX, int unitY) {
        long product = (long) x * unitX + (long) y * unitY;
        return (int) (product + 0x2000L + (product >> 63) >> 14);
    }

    /**
     * Calculates <code>value * factor / divisor</code> without losing anything in between.
     *
     * @param divisor Not 0.
     */
    static int multiplyDivide(int value, int factor, int divisor) {
        long product = (long) value * factor;
        long half = Math.abs((long) divisor) >> 1;
        return (int) ((product + ((product < 0L) ? -half : half)) / divisor);
    }

}
