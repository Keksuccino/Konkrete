package de.keksuccino.persephone.media.video.opus.silk;

/**
 * Integer arithmetic with fractional bits. A number in the format Qn is a multiple of 1 / 2^n. Everything rounds down if nothing else is written.
 */
final class FixedPoint {

    private FixedPoint() {
    }

    /**
     * Multiplies two numbers, one of them in Q16. The result is wrong if it doesn't fit into 32 bits.
     */
    static int multiplyQ16(int a, int b) {
        return (int) (((long) a * b) >> 16);
    }

    /**
     * Shifts to the right and rounds to the nearest number.
     */
    static int roundedShift(int value, int bits) {
        return ((value >> (bits - 1)) + 1) >> 1;
    }

    static int clamp16(int value) {
        return Math.min(Math.max(value, Short.MIN_VALUE), Short.MAX_VALUE);
    }

    static int clamp32(long value) {
        return (int) Math.min(Math.max(value, Integer.MIN_VALUE), Integer.MAX_VALUE);
    }

    /**
     * A good approximation of 2^bits / divisor. It's calculated the same way as the inverse in section 4.2.7.5.8.
     *
     * @param divisor Larger than 0.
     */
    static int inverse(int divisor, int bits) {
        int unusedBits = Integer.numberOfLeadingZeros(divisor) - 1;
        int normalized = divisor << unusedBits;
        int rough = (Integer.MAX_VALUE >> 2) / (normalized >> 16);
        int error = ((1 << 29) - multiplyQ16(normalized, rough)) << 3;
        int inverse = (rough << 16) + multiplyQ16(error, rough);
        return shift(inverse, bits + unusedBits - 61);
    }

    /**
     * A good approximation of dividend / divisor in Q16, made with the same method as {@link #inverse(int, int)}. Both have to be larger than 0.
     */
    static int divideQ16(int dividend, int divisor) {
        int unusedDividendBits = Integer.numberOfLeadingZeros(dividend) - 1;
        int unusedDivisorBits = Integer.numberOfLeadingZeros(divisor) - 1;
        int normalizedDividend = dividend << unusedDividendBits;
        int normalizedDivisor = divisor << unusedDivisorBits;
        int inverse = (Integer.MAX_VALUE >> 2) / (normalizedDivisor >> 16);
        int rough = multiplyQ16(normalizedDividend, inverse);
        int error = normalizedDividend - (((int) (((long) normalizedDivisor * rough) >> 32)) << 3);
        return shift(rough + multiplyQ16(error, inverse), 16 + unusedDivisorBits - unusedDividendBits - 29);
    }

    /**
     * Shifts to the left. Values that are too large for that become the largest possible one with zeros in the new bits.
     */
    static int clampedShift(int value, int bits) {
        return Math.min(Math.max(value, Integer.MIN_VALUE >> bits), Integer.MAX_VALUE >> bits) << bits;
    }

    /**
     * Shifts to the left, or to the right if the number of bits is negative.
     */
    private static int shift(int value, int bits) {
        if (bits >= 0) return clampedShift(value, bits);
        return (bits > -32) ? (value >> -bits) : 0;
    }

}
