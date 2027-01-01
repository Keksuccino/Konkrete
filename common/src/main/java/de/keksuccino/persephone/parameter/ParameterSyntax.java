package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.text.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * The only place that knows how the values of parameters look as texts. Use the methods of this class to write values in code if there is no {@link ParameterValuesBuilder}, and {@link ParameterValues} to read them.
 */
public final class ParameterSyntax {

    private ParameterSyntax() {
    }

    // ---------------------------------------- Writing ----------------------------------------

    /**
     * Writes whole numbers without decimals, like {@code 5} instead of {@code 5.0}, so they also work for parameters that only accept whole numbers.
     *
     * @throws IllegalArgumentException If the number is {@code NaN} or infinite, because no parameter accepts that.
     */
    @NotNull
    public static String write(double number) {
        if (!Double.isFinite(number)) throw new IllegalArgumentException("Parameters only accept finite numbers, but got " + number);
        return MathUtils.formatWholeNumber(number);
    }

    /**
     * Like {@link #write(double)}. {@code 0.1F} stays {@code 0.1}, while Java would convert it to a double with many more digits.
     */
    @NotNull
    public static String write(float number) {
        return write(Double.parseDouble(Float.toString(number)));
    }

    /**
     * Keeps big numbers exactly like they are, unlike {@link #write(double)}.
     */
    @NotNull
    public static String write(long number) {
        return Long.toString(number);
    }

    /**
     * Writes the lowercase name of the constant, like {@code bigger_than}. That's what the options of a {@link ParameterType#CHOICE} should look like if they come from an enum.
     */
    @NotNull
    public static String write(@NotNull Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Writes the entries of a {@linkplain Parameter#isList() list}, like {@code 1, 15}. There is no way to escape commas, so an entry with a comma in it becomes more than one.
     */
    @NotNull
    public static String writeList(@NotNull String... entries) {
        // String.join would write "null" for missing ones
        for (String entry : entries) Objects.requireNonNull(entry);
        return String.join(", ", entries);
    }

    /**
     * @see #writeList(String...)
     */
    @NotNull
    public static String writeList(@NotNull int... entries) {
        return writeList(Arrays.stream(entries).mapToObj(Integer::toString).toArray(String[]::new));
    }

    /**
     * @see #writeList(String...)
     * @see #write(double)
     */
    @NotNull
    public static String writeList(@NotNull double... entries) {
        return writeList(Arrays.stream(entries).mapToObj(ParameterSyntax::write).toArray(String[]::new));
    }

    /**
     * @see #writeList(String...)
     * @see #write(Enum)
     */
    @NotNull
    public static String writeList(@NotNull Enum<?>... entries) {
        return writeList(Arrays.stream(entries).map(ParameterSyntax::write).toArray(String[]::new));
    }

    // ---------------------------------------- Reading ----------------------------------------

    // Whitespace never matters. Everything returns NULL or the fallback for invalid and missing values.

    @Nullable
    static Boolean parseBoolean(@Nullable String value) {
        if (value == null) return null;
        String text = StringUtils.removeWhitespace(value);
        if ("true".equalsIgnoreCase(text)) return Boolean.TRUE;
        return "false".equalsIgnoreCase(text) ? Boolean.FALSE : null;
    }

    @Nullable
    static Integer parseInt(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseInt(StringUtils.removeWhitespace(value)) : null;
    }

    static int parseInt(@Nullable String value, int fallback) {
        return (value != null) ? MathUtils.parseInt(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Long parseLong(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseLong(StringUtils.removeWhitespace(value)) : null;
    }

    static long parseLong(@Nullable String value, long fallback) {
        return (value != null) ? MathUtils.parseLong(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    static float parseFloat(@Nullable String value, float fallback) {
        return (value != null) ? MathUtils.parseFloat(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

    @Nullable
    static Double parseDouble(@Nullable String value) {
        return (value != null) ? MathUtils.tryParseDouble(StringUtils.removeWhitespace(value)) : null;
    }

    static double parseDouble(@Nullable String value, double fallback) {
        return (value != null) ? MathUtils.parseDouble(StringUtils.removeWhitespace(value), fallback) : fallback;
    }

}
