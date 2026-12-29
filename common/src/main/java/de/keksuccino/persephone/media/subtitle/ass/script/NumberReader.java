package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;

/**
 * Reads numbers out of a script. There are several kinds of them, because every part of a script gets read by another function of the C library in the original renderers. All of them stop at the first character that doesn't fit, and
 * give 0 if there is no number at all.
 */
final class NumberReader {

    /** All powers that a double can have exactly. */
    private static final double[] POWERS_OF_10 = new double[23];
    /** Exponents above this one give the largest number, or 0. */
    private static final int MAX_EXPONENT = 300;
    /** How many digits of a number count. More of them don't fit into a double anyway. */
    private static final int MAX_DIGITS = 18;

    static {
        POWERS_OF_10[0] = 1.0;
        for (int i = 1; i < POWERS_OF_10.length; i++) POWERS_OF_10[i] = POWERS_OF_10[i - 1] * 10.0;
    }

    private final byte[] data;
    private final int end;
    private int position;
    private double value;

    /**
     * @param end Where the text ends. Nothing after it gets read.
     */
    NumberReader(byte @NotNull [] data, int position, int end) {
        this.data = data;
        this.position = position;
        this.end = end;
    }

    int getPosition() {
        return this.position;
    }

    void setPosition(int position) {
        this.position = position;
    }

    /**
     * The number that {@link #readDouble()} found.
     */
    double getValue() {
        return this.value;
    }

    private int peek(int position) {
        return (position < this.end) ? this.data[position] : 0;
    }

    /**
     * Reads a number like {@code -12.5} or {@code 1e3}. A comma is never part of it. White space before it gets skipped.
     *
     * @return False if there is none. The position doesn't change then.
     */
    boolean readDouble() {
        int position = this.position;
        while (isSpace(this.peek(position))) position++;
        int next = this.peek(position);
        boolean negative = next == '-';
        if (negative || (next == '+')) position++;
        long mantissa = 0L;
        int digits = 0;
        int exponent = 0;
        boolean found = false;
        boolean fraction = false;
        for (; ; position++) {
            next = this.peek(position);
            if ((next >= '0') && (next <= '9')) {
                found = true;
                if (digits < MAX_DIGITS) {
                    mantissa = (mantissa * 10L) + (next - '0');
                    if (mantissa != 0L) digits++;
                    if (fraction) exponent--;
                } else if (!fraction) {
                    exponent++;
                }
            } else if ((next == '.') && !fraction) {
                fraction = true;
            } else {
                break;
            }
        }
        if (!found) {
            this.value = 0.0;
            return false;
        }
        if ((next == 'e') || (next == 'E')) {
            position++;
            next = this.peek(position);
            boolean negativeExponent = next == '-';
            if (negativeExponent || (next == '+')) position++;
            int written = 0;
            for (; ((next = this.peek(position)) >= '0') && (next <= '9'); position++) written = Math.min((written * 10) + (next - '0'), 1_000_000);
            exponent += negativeExponent ? -written : written;
        }
        this.position = position;
        double result = scale(mantissa, exponent);
        this.value = negative ? -result : result;
        return true;
    }

    private static double scale(long mantissa, int exponent) {
        if ((exponent == 0) || (mantissa == 0L)) return mantissa;
        if (exponent < 0) return (exponent >= -22) ? (mantissa / POWERS_OF_10[-exponent]) : ((exponent >= -MAX_EXPONENT) ? (mantissa / Math.pow(10.0, -exponent)) : 0.0);
        return Math.min(mantissa * ((exponent <= 22) ? POWERS_OF_10[exponent] : Math.pow(10.0, Math.min(exponent, MAX_EXPONENT))), Double.MAX_VALUE);
    }

    /**
     * Reads a whole number like the C function strtoll does it. What is too large for an int becomes the largest one. Used for the arguments of tags.
     *
     * @param base 10 or 16. Hexadecimal numbers can start with 0x.
     */
    static int parseInt(byte @NotNull [] data, int position, int end, int base) {
        while ((position < end) && isSpace(data[position])) position++;
        boolean negative = (position < end) && (data[position] == '-');
        if (negative || ((position < end) && (data[position] == '+'))) position++;
        if ((base == 16) && isHexPrefix(data, position, end)) position += 2;
        long value = 0L;
        for (int digit; (position < end) && ((digit = Character.digit(data[position], base)) >= 0); position++) value = Math.min((value * base) + digit, 1L << 40);
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, negative ? -value : value));
    }

    /**
     * Reads a whole number like the fields of styles and events have it: decimal, or hexadecimal if it starts directly with &amp;H or 0x. What is too large for an int only keeps its lowest 32 bits.
     */
    static int parseField(byte @NotNull [] data, int position, int end) {
        int base = 10;
        if (isHexPrefix(data, position, end) || (((end - position) >= 2) && (data[position] == '&') && ((data[position + 1] | 0x20) == 'h'))) {
            base = 16;
            position += 2;
        }
        while ((position < end) && ((data[position] == ' ') || (data[position] == '\t'))) position++;
        boolean negative = (position < end) && (data[position] == '-');
        if (negative || ((position < end) && (data[position] == '+'))) position++;
        if ((base == 16) && isHexPrefix(data, position, end)) position += 2;
        int value = 0;
        for (int digit; (position < end) && ((digit = Character.digit(data[position], base)) >= 0); position++) value = (value * base) + digit;
        return negative ? -value : value;
    }

    private static boolean isHexPrefix(byte[] data, int position, int end) {
        return ((end - position) >= 2) && (data[position] == '0') && ((data[position + 1] | 0x20) == 'x');
    }

    /**
     * The white space of the C functions, which is more than the spaces and tabs that count for everything else.
     */
    static boolean isSpace(int character) {
        return (character == ' ') || ((character >= '\t') && (character <= '\r'));
    }

}
