package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;

/**
 * Checks if text is a valid number by scanning its characters. Trying to parse invalid text throws an exception, which is very slow,
 * and text that comes from users or gets checked every frame is invalid all the time.<br>
 * The checks have to accept exactly the same text as the parse methods of Java, because {@link MathUtils} parses without a try-catch after them.
 */
final class NumberSyntax {

    private NumberSyntax() {
    }

    /**
     * Follows the rules of {@link Integer#parseInt(String)} and {@link Long#parseLong(String)}.
     *
     * @param min The smallest value of the number type. The biggest one is always {@code -(min + 1)}.
     */
    static boolean isWholeNumber(@NotNull String text, long min) {
        int length = text.length();
        int index = findSignEnd(text, 0, length);
        if (index == length) return false;
        // Counts down instead of up, because the smallest value has no positive counterpart
        long limit = ((index > 0) && (text.charAt(0) == '-')) ? min : (min + 1L);
        long limitBeforeNextDigit = limit / 10L;
        long value = 0L;
        for (; index < length; index++) {
            int digit = Character.digit(text.charAt(index), 10);
            if ((digit < 0) || (value < limitBeforeNextDigit)) return false;
            value *= 10L;
            if (value < (limit + digit)) return false;
            value -= digit;
        }
        return true;
    }

    /**
     * Follows the rules of {@link Double#parseDouble(String)} and {@link Float#parseFloat(String)}, which are the same.
     * They also allow spaces around the number, {@code NaN}, {@code Infinity}, type suffixes ({@code 5d}) and hexadecimal numbers ({@code 0x1p3}).
     */
    static boolean isJavaDecimal(@NotNull String text) {
        int start = 0;
        int end = text.length();
        while ((start < end) && (text.charAt(start) <= ' ')) start++;
        while ((start < end) && (text.charAt(end - 1) <= ' ')) end--;
        start = findSignEnd(text, start, end);
        if (matches(text, start, end, "NaN") || matches(text, start, end, "Infinity")) return true;
        if (((end - start) > 2) && (text.charAt(start) == '0') && ((text.charAt(start + 1) == 'x') || (text.charAt(start + 1) == 'X'))) return isParsable(text);
        int numberEnd = findDecimalEnd(text, start, end);
        if (numberEnd < 0) return false;
        return (numberEnd == end) || ((numberEnd == (end - 1)) && ("fFdD".indexOf(text.charAt(numberEnd)) >= 0));
    }

    /**
     * Only allows digits with an optional sign, decimal point and exponent, like {@code -12.5} or {@code 1e3}.
     */
    static boolean isPlainDecimal(@NotNull String text) {
        int length = text.length();
        return findDecimalEnd(text, findSignEnd(text, 0, length), length) == length;
    }

    /**
     * @return The index after the last character that belongs to the number, or -1 if there is no number at the start.
     */
    private static int findDecimalEnd(@NotNull String text, int start, int end) {
        int index = findDigitsEnd(text, start, end);
        int digits = index - start;
        if ((index < end) && (text.charAt(index) == '.')) {
            int fractionStart = index + 1;
            index = findDigitsEnd(text, fractionStart, end);
            digits += index - fractionStart;
        }
        if (digits == 0) return -1;
        if ((index < end) && ((text.charAt(index) == 'e') || (text.charAt(index) == 'E'))) {
            int exponentStart = findSignEnd(text, index + 1, end);
            int exponentEnd = findDigitsEnd(text, exponentStart, end);
            if (exponentEnd > exponentStart) return exponentEnd;
        }
        return index;
    }

    private static int findDigitsEnd(@NotNull String text, int start, int end) {
        int index = start;
        while ((index < end) && (text.charAt(index) >= '0') && (text.charAt(index) <= '9')) index++;
        return index;
    }

    private static int findSignEnd(@NotNull String text, int start, int end) {
        return ((start < end) && ((text.charAt(start) == '-') || (text.charAt(start) == '+'))) ? (start + 1) : start;
    }

    private static boolean matches(@NotNull String text, int start, int end, @NotNull String expected) {
        return ((end - start) == expected.length()) && text.startsWith(expected, start);
    }

    /**
     * Hexadecimal numbers are too rare to be worth an own scanner.
     */
    private static boolean isParsable(@NotNull String text) {
        try {
            Double.parseDouble(text);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

}
