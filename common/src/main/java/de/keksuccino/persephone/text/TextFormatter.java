package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.Iterator;

/**
 * Turns values into text that is easy to read.<br>
 * Use {@link de.keksuccino.persephone.file.FileUtils#formatSize(long)} for file sizes, and {@link de.keksuccino.persephone.math.MathUtils#formatDecimal(double, int)} for decimal numbers.
 */
public final class TextFormatter {

    private static final String[] DURATION_UNITS = {"d", "h", "m", "s"};

    private TextFormatter() {
    }

    // ---------------------------------------- Time ----------------------------------------

    /**
     * Formats a duration like a video player, for example {@code 0:07}, {@code 5:09} or {@code 1:05:09}. Leaves out everything below a second.
     */
    @NotNull
    public static String formatClock(@NotNull Duration duration) {
        Duration absolute = duration.abs();
        StringBuilder result = new StringBuilder();
        if (duration.isNegative() && (absolute.toSeconds() > 0L)) result.append('-');
        long hours = absolute.toHours();
        if (hours > 0L) {
            result.append(hours).append(':');
            appendTwoDigits(result, absolute.toMinutesPart());
        } else {
            result.append(absolute.toMinutesPart());
        }
        result.append(':');
        appendTwoDigits(result, absolute.toSecondsPart());
        return result.toString();
    }

    private static void appendTwoDigits(@NotNull StringBuilder result, int number) {
        if (number < 10) result.append('0');
        result.append(number);
    }

    /**
     * Works like {@link #formatDuration(Duration, int)}, with all units.
     */
    @NotNull
    public static String formatDuration(@NotNull Duration duration) {
        return formatDuration(duration, DURATION_UNITS.length);
    }

    /**
     * Formats a duration with its units, for example {@code 1d 2h 5m 3s}. Units that are 0 get left out. Everything below a second gets formatted like {@code 250ms}.
     *
     * @param maxUnits How many units the text can have, starting with the first one that isn't 0. With 2 units, {@code 1d 2h 5m 3s} becomes {@code 1d 2h}. The rest gets cut off.
     */
    @NotNull
    public static String formatDuration(@NotNull Duration duration, int maxUnits) {
        if (maxUnits < 1) throw new IllegalArgumentException("A duration needs at least one unit: " + maxUnits);
        Duration absolute = duration.abs();
        String sign = duration.isNegative() ? "-" : "";
        if (absolute.toSeconds() == 0L) return (absolute.toMillis() == 0L) ? "0s" : (sign + absolute.toMillis() + "ms");
        long[] values = {absolute.toDaysPart(), absolute.toHoursPart(), absolute.toMinutesPart(), absolute.toSecondsPart()};
        int firstUnit = 0;
        while (values[firstUnit] == 0L) firstUnit++;
        StringBuilder result = new StringBuilder(sign);
        for (int unit = firstUnit; (unit < values.length) && ((unit - firstUnit) < maxUnits); unit++) {
            if (values[unit] == 0L) continue;
            if (unit > firstUnit) result.append(' ');
            result.append(values[unit]).append(DURATION_UNITS[unit]);
        }
        return result.toString();
    }

    // ---------------------------------------- Numbers ----------------------------------------

    /**
     * Puts a comma between every three digits, like {@code 1,000,000}. Only for text that players don't see, like logs, because a comma means something else in many languages. Use
     * {@link Translations#formatNumber(long)} for everything else.
     */
    @NotNull
    public static String groupDigits(long number) {
        return groupDigits(number, ",");
    }

    /**
     * Puts a separator between every three digits. Languages use different ones, for example a dot in German, so use {@link Translations#formatNumber(long)} for text that players see.
     */
    @NotNull
    public static String groupDigits(long number, @NotNull String separator) {
        String digits = Long.toString(number);
        int start = (number < 0L) ? 1 : 0;
        // The first group has one to three digits, all others have three
        int groupEnd = start + ((digits.length() - start - 1) % 3) + 1;
        if (groupEnd == digits.length()) return digits;
        StringBuilder result = new StringBuilder(digits.length() * 2).append(digits, 0, groupEnd);
        for (int i = groupEnd; i < digits.length(); i += 3) {
            result.append(separator).append(digits, i, i + 3);
        }
        return result.toString();
    }

    // ---------------------------------------- Lists ----------------------------------------

    /**
     * Joins values with a special separator before the last one. With {@code ", "} and {@code " and "}, the result is something like {@code a, b and c}.
     */
    @NotNull
    public static String joinList(@NotNull Iterable<?> values, @NotNull String separator, @NotNull String lastSeparator) {
        StringBuilder result = new StringBuilder();
        Iterator<?> iterator = values.iterator();
        boolean first = true;
        while (iterator.hasNext()) {
            Object value = iterator.next();
            if (!first) result.append(iterator.hasNext() ? separator : lastSeparator);
            first = false;
            result.append(value);
        }
        return result.toString();
    }

}
