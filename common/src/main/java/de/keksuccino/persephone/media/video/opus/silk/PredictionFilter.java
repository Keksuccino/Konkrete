package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.NotNull;

/**
 * Converts normalized line spectral frequencies to the coefficients of the short-term prediction filter (LPC, sections 4.2.7.5.6 to 4.2.7.5.8). The coefficients have to be exactly the ones that the
 * encoder used, because errors would add up over time.
 */
final class PredictionFilter {

    /** Table 28: cosines from 0 to pi (Q12). */
    private static final int[] COSINES = {
            4096, 4095, 4091, 4085,
            4076, 4065, 4052, 4036,
            4017, 3997, 3973, 3948,
            3920, 3889, 3857, 3822,
            3784, 3745, 3703, 3659,
            3613, 3564, 3513, 3461,
            3406, 3349, 3290, 3229,
            3166, 3102, 3035, 2967,
            2896, 2824, 2751, 2676,
            2599, 2520, 2440, 2359,
            2276, 2191, 2106, 2019,
            1931, 1842, 1751, 1660,
            1568, 1474, 1380, 1285,
            1189, 1093, 995, 897,
            799, 700, 601, 501,
            401, 301, 201, 101,
            0, -101, -201, -301,
            -401, -501, -601, -700,
            -799, -897, -995, -1093,
            -1189, -1285, -1380, -1474,
            -1568, -1660, -1751, -1842,
            -1931, -2019, -2106, -2191,
            -2276, -2359, -2440, -2520,
            -2599, -2676, -2751, -2824,
            -2896, -2967, -3035, -3102,
            -3166, -3229, -3290, -3349,
            -3406, -3461, -3513, -3564,
            -3613, -3659, -3703, -3745,
            -3784, -3822, -3857, -3889,
            -3920, -3948, -3973, -3997,
            -4017, -4036, -4052, -4065,
            -4076, -4085, -4091, -4095,
            -4096
    };
    /** Table 27: the order of the frequencies that gives the best precision. */
    private static final int[] ORDER_NARROW = {0, 9, 6, 3, 4, 5, 8, 1, 2, 7};
    private static final int[] ORDER_WIDE = {0, 15, 8, 7, 4, 11, 12, 3, 2, 13, 10, 5, 6, 9, 14, 1};

    private static final int MAX_RANGE_ROUNDS = 10;
    private static final int MAX_GAIN_ROUNDS = 16;
    /** The largest reflection coefficient of a filter that counts as stable, about 0.99975 (Q24). */
    private static final int MAX_REFLECTION = 16773022;
    /** The smallest inverse of the prediction gain that is allowed, about 1 / 10000 (Q30). */
    private static final int MIN_INVERSE_GAIN = 107374;
    /** About 0.99 (Q16). */
    private static final int DAMPING = 64881;

    /** The cosines of the frequencies, already in the right order (Q17). */
    private final int[] cosines = new int[LineSpectrumCodebook.MAX_ORDER];
    /** The first half of the polynomials P and Q, which are symmetric (Q16). */
    private final int[] evenPolynomial = new int[(LineSpectrumCodebook.MAX_ORDER / 2) + 1];
    private final int[] oddPolynomial = new int[(LineSpectrumCodebook.MAX_ORDER / 2) + 1];
    /** The coefficients with a higher precision (Q17). */
    private final int[] precise = new int[LineSpectrumCodebook.MAX_ORDER];
    private final int[] recursion = new int[LineSpectrumCodebook.MAX_ORDER];
    private int inverseGain;

    /**
     * Calculates the filter for a frame.
     *
     * @param frequencies The stabilized frequencies (Q15).
     * @param order 10 or 16.
     * @param coefficients Gets the coefficients (Q12). All of them fit into 16 bits.
     */
    void create(int @NotNull [] frequencies, int order, int @NotNull [] coefficients) {
        int[] positions = (order == LineSpectrumCodebook.MAX_ORDER) ? ORDER_WIDE : ORDER_NARROW;
        for (int i = 0; i < order; i++) {
            int index = frequencies[i] >> 8;
            int fraction = frequencies[i] & 255;
            this.cosines[positions[i]] = ((COSINES[index] << 8) + ((COSINES[index + 1] - COSINES[index]) * fraction) + 4) >> 3;
        }
        int half = order / 2;
        this.createPolynomial(this.evenPolynomial, 0, half);
        this.createPolynomial(this.oddPolynomial, 1, half);
        int[] precise = this.precise;
        for (int i = 0; i < half; i++) {
            int even = this.evenPolynomial[i + 1] + this.evenPolynomial[i];
            int odd = this.oddPolynomial[i + 1] - this.oddPolynomial[i];
            precise[i] = -odd - even;
            precise[order - 1 - i] = odd - even;
        }
        this.limitRange(order);
        this.round(order, coefficients);
        for (int round = 0; (round < MAX_GAIN_ROUNDS) && !this.isStable(coefficients, order); round++) {
            // The last round makes all coefficients 0
            this.expandBandwidth(order, (1 << 16) - (2 << round));
            this.round(order, coefficients);
        }
    }

    /**
     * Calculates the filter for a missing frame, with the same parameters as {@link #create(int[], int, int[])}. The resonances get a bit wider, because a filter that isn't made for its input could
     * ring for a very long time otherwise. {@link #getInverseGain()} belongs to the changed filter after this.
     */
    void createDamped(int @NotNull [] frequencies, int order, int @NotNull [] coefficients) {
        this.create(frequencies, order, coefficients);
        this.expandBandwidth(order, DAMPING);
        this.round(order, coefficients);
        // Also calculates the gain
        this.isStable(coefficients, order);
    }

    /**
     * By how much the last created filter reduces the energy of a signal that fits to it (Q30). The synthesis amplifies white noise by the opposite of that.
     */
    int getInverseGain() {
        return this.inverseGain;
    }

    /**
     * Multiplies the polynomials 1 - 2 cos(f) z^-1 + z^-2 of every second frequency.
     */
    private void createPolynomial(int @NotNull [] polynomial, int offset, int half) {
        polynomial[0] = 1 << 16;
        polynomial[1] = -this.cosines[offset];
        for (int k = 1; k < half; k++) {
            long cosine = this.cosines[(2 * k) + offset];
            // The product is symmetric, so the next coefficient is the same as the one before the middle. This goes backwards, because every value needs the previous state of the ones before it.
            polynomial[k + 1] = (polynomial[k - 1] << 1) - (int) (((cosine * polynomial[k]) + (1 << 15)) >> 16);
            for (int j = k; j > 1; j--) polynomial[j] += polynomial[j - 2] - (int) (((cosine * polynomial[j - 1]) + (1 << 15)) >> 16);
            polynomial[1] -= (int) cosine;
        }
    }

    /**
     * Makes the coefficients small enough for 16 bits in Q12 (section 4.2.7.5.7).
     */
    private void limitRange(int order) {
        int[] precise = this.precise;
        for (int round = 0; round < MAX_RANGE_ROUNDS; round++) {
            int largest = 0;
            int position = 0;
            for (int i = 0; i < order; i++) {
                int magnitude = Math.abs(precise[i]);
                if (magnitude > largest) {
                    largest = magnitude;
                    position = i;
                }
            }
            largest = Math.min(FixedPoint.roundedShift(largest, 5), 163838);
            if (largest <= Short.MAX_VALUE) return;
            this.expandBandwidth(order, 65470 - (((largest - Short.MAX_VALUE) << 14) / ((largest * (position + 1)) >> 2)));
        }
        for (int i = 0; i < order; i++) precise[i] = FixedPoint.clamp16(FixedPoint.roundedShift(precise[i], 5)) << 5;
    }

    /**
     * Multiplies the coefficients with the first, second, third... power of a factor below 1 (Q16), which moves the poles of the filter away from the unit circle.
     */
    private void expandBandwidth(int order, int factor) {
        int power = factor;
        for (int i = 0; i < order; i++) {
            this.precise[i] = FixedPoint.multiplyQ16(this.precise[i], power);
            power = (int) ((((long) factor * power) + (1 << 15)) >> 16);
        }
    }

    private void round(int order, int @NotNull [] coefficients) {
        for (int i = 0; i < order; i++) coefficients[i] = FixedPoint.roundedShift(this.precise[i], 5);
    }

    /**
     * Calculates the reflection coefficients to find out if the filter is stable and doesn't amplify too much (section 4.2.7.5.8).
     */
    private boolean isStable(int @NotNull [] coefficients, int order) {
        int[] row = this.recursion;
        int sum = 0;
        for (int i = 0; i < order; i++) {
            sum += coefficients[i];
            row[i] = coefficients[i] << 12;
        }
        if (sum > 4096) return false;
        int inverseGain = 1 << 30;
        for (int k = order - 1; ; k--) {
            if (Math.abs(row[k]) > MAX_REFLECTION) return false;
            int reflection = -row[k] << 7;
            int divisor = (1 << 30) - multiplyHigh(reflection, reflection);
            inverseGain = multiplyHigh(inverseGain, divisor) << 2;
            if (inverseGain < MIN_INVERSE_GAIN) return false;
            if (k == 0) {
                this.inverseGain = inverseGain;
                return true;
            }
            int bits = 32 - Integer.numberOfLeadingZeros(divisor);
            int factor = FixedPoint.inverse(divisor, bits + 30);
            // Two values of the next row need the same two values of this one
            for (int i = 0; i < ((k + 1) >> 1); i++) {
                int first = row[i];
                int second = row[k - 1 - i];
                long newFirst = scale(first, second, reflection, factor, bits);
                long newSecond = scale(second, first, reflection, factor, bits);
                // Broken frames can give numbers that are too large for 32 bits (RFC 8251, section 6)
                if ((newFirst != (int) newFirst) || (newSecond != (int) newSecond)) return false;
                row[i] = (int) newFirst;
                row[k - 1 - i] = (int) newSecond;
            }
        }
    }

    private static long scale(int value, int mirrored, int reflection, int factor, int bits) {
        int difference = FixedPoint.clamp32(value - ((((long) mirrored * reflection) + (1 << 30)) >> 31));
        return (((long) difference * factor) + (1L << (bits - 1))) >> bits;
    }

    private static int multiplyHigh(int a, int b) {
        return (int) (((long) a * b) >> 32);
    }

}
