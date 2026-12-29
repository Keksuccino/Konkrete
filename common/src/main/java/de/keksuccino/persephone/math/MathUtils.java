package de.keksuccino.persephone.math;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Parses, limits, rounds, formats and blends numbers, and calculates with angles.<br>
 * There are more specialized classes for other topics: {@link Easing}, {@link GeometryUtils}, {@link RandomUtils} and {@link NoiseUtils}.<br>
 * Be careful with timestamps and other big longs: if a method has no version for longs, Java picks the one for floats, which is way too inaccurate for them.
 * Cast at least one of the parameters to double to get the one for doubles.
 */
// IntelliJ wants to replace the code of the clamp methods with Math.clamp, but that throws an exception if min is greater than max
@SuppressWarnings("MathClampMigration")
public final class MathUtils {

    /** A full circle in radians. Use {@link Math#TAU} for doubles. */
    public static final float TAU = (float) Math.TAU;
    /** Multiply degrees with it to get radians. Use {@link Math#toRadians(double)} for doubles. */
    public static final float DEG_TO_RAD = (float) (Math.PI / 180.0D);
    /** Multiply radians with it to get degrees. Use {@link Math#toDegrees(double)} for doubles. */
    public static final float RAD_TO_DEG = (float) (180.0D / Math.PI);

    private static final double[] POWERS_OF_TEN = {1.0D, 1.0E1D, 1.0E2D, 1.0E3D, 1.0E4D, 1.0E5D, 1.0E6D, 1.0E7D, 1.0E8D, 1.0E9D};
    /** Up to this size, scaling a number to round it is off by less than {@link #ROUNDING_TIE_TOLERANCE}. */
    private static final double MAX_FAST_ROUNDING_VALUE = 0x1p30;
    private static final double ROUNDING_TIE_TOLERANCE = 1.0E-6D;

    private MathUtils() {
    }

    // ---------------------------------------- Checking Text ----------------------------------------

    /**
     * @return If {@link Integer#parseInt(String)} can read the text. It allows no spaces and no decimal point.
     */
    @Contract("null -> false")
    public static boolean isInteger(@Nullable String text) {
        return (text != null) && NumberSyntax.isWholeNumber(text, Integer.MIN_VALUE);
    }

    /**
     * @return If {@link Long#parseLong(String)} can read the text. It allows no spaces and no decimal point.
     */
    @Contract("null -> false")
    public static boolean isLong(@Nullable String text) {
        return (text != null) && NumberSyntax.isWholeNumber(text, Long.MIN_VALUE);
    }

    /**
     * @return If {@link Float#parseFloat(String)} can read the text. It also reads things like {@code NaN}, {@code Infinity} and {@code 5f}, see {@link #isFiniteNumber(String)}.
     */
    @Contract("null -> false")
    public static boolean isFloat(@Nullable String text) {
        return (text != null) && NumberSyntax.isJavaDecimal(text);
    }

    /**
     * @return If {@link Double#parseDouble(String)} can read the text. It also reads things like {@code NaN}, {@code Infinity} and {@code 5d}, see {@link #isFiniteNumber(String)}.
     */
    @Contract("null -> false")
    public static boolean isDouble(@Nullable String text) {
        return (text != null) && NumberSyntax.isJavaDecimal(text);
    }

    /**
     * Checks text without a decimal point with {@link #isInteger(String)}, and text with one with {@link #isDouble(String)}. {@link #isFiniteNumber(String)} is almost always the better choice,
     * because this rule has surprising results: {@code 1.0e3} and {@code 5.0d} are valid, but {@code 1e3} and {@code 3000000000} are not.
     */
    @Contract("null -> false")
    public static boolean isIntegerOrDouble(@Nullable String text) {
        return (text != null) && ((text.indexOf('.') >= 0) ? isDouble(text) : isInteger(text));
    }

    /**
     * The strict version of {@link #isDouble(String)}. Best for text that comes from users.
     *
     * @return If the text is a normal number, like {@code 5}, {@code -12.5} or {@code 1e3}, that is not too big for a double.
     */
    @Contract("null -> false")
    public static boolean isFiniteNumber(@Nullable String text) {
        return (text != null) && NumberSyntax.isPlainDecimal(text) && Double.isFinite(Double.parseDouble(text));
    }

    // ---------------------------------------- Parsing ----------------------------------------

    /**
     * @return The number, or the fallback if the text is no valid integer, see {@link #isInteger(String)}.
     */
    public static int parseInt(@Nullable String text, int fallback) {
        return isInteger(text) ? Integer.parseInt(text) : fallback;
    }

    /**
     * Like {@link #parseInt(String, int)}, but limits the parsed number to the range. The fallback is allowed to be outside of it.
     */
    public static int parseInt(@Nullable String text, int fallback, int min, int max) {
        return isInteger(text) ? clamp(Integer.parseInt(text), min, max) : fallback;
    }

    /**
     * @return The number, or the fallback if the text is no valid long, see {@link #isLong(String)}.
     */
    public static long parseLong(@Nullable String text, long fallback) {
        return isLong(text) ? Long.parseLong(text) : fallback;
    }

    /**
     * Like {@link #parseLong(String, long)}, but limits the parsed number to the range. The fallback is allowed to be outside of it.
     */
    public static long parseLong(@Nullable String text, long fallback, long min, long max) {
        return isLong(text) ? clamp(Long.parseLong(text), min, max) : fallback;
    }

    /**
     * @return The number, or the fallback if the text is no valid float, {@code NaN} or infinite. Numbers that are too big for a float count as infinite.
     */
    public static float parseFloat(@Nullable String text, float fallback) {
        return isFloat(text) ? finiteOr(Float.parseFloat(text), fallback) : fallback;
    }

    /**
     * Like {@link #parseFloat(String, float)}, but limits the parsed number to the range. The fallback is allowed to be outside of it.
     */
    public static float parseFloat(@Nullable String text, float fallback, float min, float max) {
        float value = parseFloat(text, Float.NaN);
        return Float.isNaN(value) ? fallback : clamp(value, min, max);
    }

    /**
     * @return The number, or the fallback if the text is no valid double, {@code NaN} or infinite. Numbers that are too big for a double count as infinite.
     */
    public static double parseDouble(@Nullable String text, double fallback) {
        return isDouble(text) ? finiteOr(Double.parseDouble(text), fallback) : fallback;
    }

    /**
     * Like {@link #parseDouble(String, double)}, but limits the parsed number to the range. The fallback is allowed to be outside of it.
     */
    public static double parseDouble(@Nullable String text, double fallback, double min, double max) {
        double value = parseDouble(text, Double.NaN);
        return Double.isNaN(value) ? fallback : clamp(value, min, max);
    }

    /**
     * @return The number, or null if the text is no valid integer, see {@link #isInteger(String)}.
     */
    @Nullable
    public static Integer tryParseInt(@Nullable String text) {
        return isInteger(text) ? Integer.valueOf(text) : null;
    }

    /**
     * @return The number, or null if the text is no valid long, see {@link #isLong(String)}.
     */
    @Nullable
    public static Long tryParseLong(@Nullable String text) {
        return isLong(text) ? Long.valueOf(text) : null;
    }

    /**
     * @return The number, or null in all cases where {@link #parseFloat(String, float)} returns the fallback.
     */
    @Nullable
    public static Float tryParseFloat(@Nullable String text) {
        float value = parseFloat(text, Float.NaN);
        return Float.isNaN(value) ? null : Float.valueOf(value);
    }

    /**
     * @return The number, or null in all cases where {@link #parseDouble(String, double)} returns the fallback.
     */
    @Nullable
    public static Double tryParseDouble(@Nullable String text) {
        double value = parseDouble(text, Double.NaN);
        return Double.isNaN(value) ? null : Double.valueOf(value);
    }

    // ---------------------------------------- Limits and Comparisons ----------------------------------------

    /**
     * Limits the value to the range. Unlike {@link Math#clamp(long, int, int)}, it never throws an exception.
     * It returns {@code max} if {@code min} is greater than {@code max}, which happens a lot with ranges like {@code 0} to {@code size - 1}.
     */
    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Limits the value to the range, and never throws an exception. Returns {@code max} if {@code min} is greater than {@code max}, like {@link #clamp(int, int, int)}.
     */
    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Limits the value to the range, and never throws an exception. Returns {@code max} if {@code min} is greater than {@code max}, like {@link #clamp(int, int, int)}. {@code NaN} stays {@code NaN},
     * see {@link #finiteOr(float, float)}.
     */
    public static float clamp(float value, float min, float max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Limits the value to the range, and never throws an exception. Returns {@code max} if {@code min} is greater than {@code max}, like {@link #clamp(int, int, int)}. {@code NaN} stays {@code NaN},
     * see {@link #finiteOr(double, double)}.
     */
    public static double clamp(double value, double min, double max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Limits the value to 0 to 1, the range of things like progress, opacity and volume. {@code NaN} stays {@code NaN}, for example for a progress that got calculated as 0 / 0, see
     * {@link #finiteOr(float, float)}.
     */
    public static float clamp01(float value) {
        return clamp(value, 0.0F, 1.0F);
    }

    /**
     * Limits the value to 0 to 1, the range of things like progress, opacity and volume. {@code NaN} stays {@code NaN}, for example for a progress that got calculated as 0 / 0, see
     * {@link #finiteOr(double, double)}.
     */
    public static double clamp01(double value) {
        return clamp(value, 0.0D, 1.0D);
    }

    /**
     * @return If the value is in the range. Both ends are part of it.
     */
    public static boolean isInRange(long value, long min, long max) {
        return (value >= min) && (value <= max);
    }

    /**
     * @return If the value is in the range. Both ends are part of it.
     */
    public static boolean isInRange(double value, double min, double max) {
        return (value >= min) && (value <= max);
    }

    /**
     * @return The value, or the fallback if the value is {@code NaN} or infinite.
     */
    public static float finiteOr(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    /**
     * @return The value, or the fallback if the value is {@code NaN} or infinite.
     */
    public static double finiteOr(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    /**
     * Compares calculated numbers, which are almost never exactly equal.
     *
     * @param epsilon The biggest difference that still counts as equal.
     */
    public static boolean approxEquals(float first, float second, float epsilon) {
        // The first check is for infinite numbers, their difference is NaN
        return (first == second) || (Math.abs(first - second) <= epsilon);
    }

    /**
     * Compares calculated numbers, which are almost never exactly equal, like {@link #approxEquals(float, float, float)}.
     *
     * @param epsilon The biggest difference that still counts as equal.
     */
    public static boolean approxEquals(double first, double second, double epsilon) {
        return (first == second) || (Math.abs(first - second) <= epsilon);
    }

    /**
     * Checks if two numbers are close to each other. Best for timestamps, because it is always exact, unlike the versions for floats and doubles.
     *
     * @param epsilon The biggest difference that still counts as equal.
     */
    public static boolean approxEquals(long first, long second, long epsilon) {
        // The difference can be too big for a long, but always fits into an unsigned one
        return (first == second) || ((epsilon > 0L) && (Long.compareUnsigned(Math.max(first, second) - Math.min(first, second), epsilon) <= 0));
    }

    // ---------------------------------------- Rounding ----------------------------------------

    /**
     * Rounds to a number of decimal places the way people expect it, so 1.005 becomes 1.01, even if doubles can only store 1.00499999999999989.
     * A 5 always rounds away from zero.<br>
     * That doesn't always work for floats, because Java converts them to doubles first, and 1.005F becomes 1.00499999523162842.
     *
     * @param places How many decimal places to keep. Can't be negative.
     */
    public static double round(double value, int places) {
        if (places < 0) throw new IllegalArgumentException("Decimal places can't be negative: " + places);
        // Calculating with doubles gives the same result as BigDecimal here, but is a lot faster. It only is too inaccurate for numbers
        // that are very big or (almost) exactly between two results. The division is always exact enough, because both of its numbers are exact.
        if (places < POWERS_OF_TEN.length) {
            double scaled = value * POWERS_OF_TEN[places];
            double rounded = Math.rint(scaled);
            // Adding 0 turns -0 into 0
            if ((Math.abs(scaled) < MAX_FAST_ROUNDING_VALUE) && (Math.abs(Math.abs(scaled - rounded) - 0.5D) > ROUNDING_TIE_TOLERANCE)) return (rounded / POWERS_OF_TEN[places]) + 0.0D;
        }
        if (!Double.isFinite(value)) return value;
        BigDecimal decimal = BigDecimal.valueOf(value);
        return (decimal.scale() <= places) ? (value + 0.0D) : decimal.setScale(places, RoundingMode.HALF_UP).doubleValue();
    }

    /**
     * Rounds down to an integer, also for negative numbers (a simple cast rounds them up). Numbers that don't fit into an integer become the closest possible one, and {@code NaN} becomes 0.
     */
    public static int floorToInt(double value) {
        return (int) Math.floor(value);
    }

    /**
     * Rounds up to an integer. Numbers that don't fit into an integer become the closest possible one, and {@code NaN} becomes 0.
     */
    public static int ceilToInt(double value) {
        return (int) Math.ceil(value);
    }

    /**
     * Rounds to the nearest multiple of the step. Values exactly between two multiples get rounded up, also negative ones, so with a step of 10, 5 becomes 10 and -5 becomes 0.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into an integer.
     */
    public static int snapToStep(int value, int step) {
        return Math.toIntExact(snapToStep((long) value, step));
    }

    /**
     * Rounds to the nearest multiple of the step. Values exactly between two multiples get rounded up, also negative ones, so with a step of 10, 5 becomes 10 and -5 becomes 0.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into a long.
     */
    public static long snapToStep(long value, long step) {
        long remainder = getStepRemainder(value, step);
        return (remainder >= (step - remainder)) ? Math.addExact(value, step - remainder) : Math.subtractExact(value, remainder);
    }

    /**
     * Rounds to the nearest multiple of the step, without the typical rounding errors of steps like 0.1. Values exactly between two multiples get rounded up, also negative ones. {@code NaN} and
     * infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite, and should have the same type as the value. A float step gets inaccurate when Java converts it to a double.
     */
    public static float snapToStep(float value, float step) {
        return StepRounding.roundToNearest(value, step);
    }

    /**
     * Rounds to the nearest multiple of the step, without the typical rounding errors of steps like 0.1. Values exactly between two multiples get rounded up, also negative ones. {@code NaN} and
     * infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite. <b>Never use a float like {@code 0.1F}</b>, because Java converts it to 0.10000000149011612, and then 0.3 becomes 0.30000000447034836.
     */
    public static double snapToStep(double value, double step) {
        return StepRounding.roundToNearest(value, step);
    }

    /**
     * Rounds down to a multiple of the step.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into an integer.
     */
    public static int floorToStep(int value, int step) {
        return Math.toIntExact(floorToStep((long) value, step));
    }

    /**
     * Rounds down to a multiple of the step.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into a long.
     */
    public static long floorToStep(long value, long step) {
        return Math.subtractExact(value, getStepRemainder(value, step));
    }

    /**
     * Rounds down to a multiple of the step, without the typical rounding errors of steps like 0.1. The result is never greater than the value. {@code NaN} and infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite, and should have the same type as the value. A float step gets inaccurate when Java converts it to a double.
     */
    public static float floorToStep(float value, float step) {
        return StepRounding.roundDown(value, step);
    }

    /**
     * Rounds down to a multiple of the step, without the typical rounding errors of steps like 0.1. The result is never greater than the value. {@code NaN} and infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite. <b>Never use a float like {@code 0.1F}</b>, because Java converts it to 0.10000000149011612, which is another step.
     */
    public static double floorToStep(double value, double step) {
        return StepRounding.roundDown(value, step);
    }

    /**
     * Rounds up to a multiple of the step, for example to align an offset.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into an integer.
     */
    public static int ceilToStep(int value, int step) {
        return Math.toIntExact(ceilToStep((long) value, step));
    }

    /**
     * Rounds up to a multiple of the step, for example to align an offset.
     *
     * @param step Has to be greater than 0.
     * @throws ArithmeticException If the result doesn't fit into a long.
     */
    public static long ceilToStep(long value, long step) {
        long remainder = getStepRemainder(value, step);
        return (remainder == 0L) ? value : Math.addExact(value, step - remainder);
    }

    /**
     * Rounds up to a multiple of the step, without the typical rounding errors of steps like 0.1. The result is never smaller than the value. {@code NaN} and infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite, and should have the same type as the value. A float step gets inaccurate when Java converts it to a double.
     */
    public static float ceilToStep(float value, float step) {
        // Subtracting from 0 never returns -0, unlike a minus in front of the call
        return 0.0F - floorToStep(-value, step);
    }

    /**
     * Rounds up to a multiple of the step, without the typical rounding errors of steps like 0.1. The result is never smaller than the value. {@code NaN} and infinite values stay the same.
     *
     * @param step Has to be greater than 0 and finite. <b>Never use a float like {@code 0.1F}</b>, because Java converts it to 0.10000000149011612, which is another step.
     */
    public static double ceilToStep(double value, double step) {
        return 0.0D - floorToStep(-value, step);
    }

    private static long getStepRemainder(long value, long step) {
        if (step <= 0L) throw new IllegalArgumentException("Step has to be greater than 0: " + step);
        return Math.floorMod(value, step);
    }

    // ---------------------------------------- Formatting ----------------------------------------

    /**
     * Formats whole numbers without decimal places, so {@code 5.0} becomes {@code 5}. Works for whole numbers of any size and never uses the scientific notation for them.
     * All other numbers look like in {@link Double#toString(double)}. Floats can get a lot of decimal places when Java converts them to doubles, see {@link #formatDecimal(double, int)}.
     */
    @NotNull
    public static String formatWholeNumber(double value) {
        if (!Double.isFinite(value) || (value != Math.rint(value))) return Double.toString(value);
        // BigDecimal.valueOf would change digits of big numbers, only its constructor is exact
        return (Math.abs(value) < 0x1p63) ? Long.toString((long) value) : new BigDecimal(value).toPlainString();
    }

    /**
     * Formats a number without unneeded zeros and never uses the scientific notation. The decimal separator is always a dot, no matter which language the system uses. With 2 places, {@code 1.005}
     * becomes {@code 1.01}, {@code 2.50} becomes {@code 2.5} and {@code 3.0} becomes {@code 3}.
     *
     * @param maxPlaces How many decimal places the text can have, see {@link #round(double, int)}. Can't be negative.
     * @return The number as text, or {@code NaN}, {@code Infinity} and {@code -Infinity} for values that are no finite number. Use {@link #finiteOr(double, double)} first if players shouldn't see
     *         that.
     */
    @NotNull
    public static String formatDecimal(double value, int maxPlaces) {
        double rounded = round(value, maxPlaces);
        if (!Double.isFinite(rounded) || (rounded == Math.rint(rounded))) return formatWholeNumber(rounded);
        double size = Math.abs(rounded);
        // Double.toString is a lot faster, but uses the scientific notation outside of this range
        return ((size >= 1.0E-3D) && (size < 1.0E7D)) ? Double.toString(rounded) : BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
    }

    // ---------------------------------------- Interpolation ----------------------------------------

    /**
     * Blends between two values. The order of the parameters is different from Minecraft's {@code Mth.lerp}, which has the progress first.
     *
     * @param progress 0 gives exactly {@code from}, 1 gives exactly {@code to}. Doesn't get limited, so values outside of that go past the ends.
     */
    public static float lerp(float from, float to, float progress) {
        // Without the check, rounding errors could make the result slightly miss the end
        return (progress == 1.0F) ? to : (from + (to - from) * progress);
    }

    /**
     * Blends between two values: a progress of 0 gives {@code from}, and 1 gives {@code to}. The progress doesn't get limited and is the last parameter, unlike in Minecraft's {@code Mth.lerp}.
     *
     * @see #lerp(float, float, float)
     */
    public static double lerp(double from, double to, double progress) {
        return (progress == 1.0D) ? to : (from + (to - from) * progress);
    }

    /**
     * The opposite of {@link #lerp(float, float, float)}. Calculates where the value is between two others, for example to get the handle position of a slider.
     * The order of the parameters is different from Minecraft's {@code Mth.inverseLerp}, which has the value first.
     *
     * @return 0 for {@code from} and 1 for {@code to}. Doesn't get limited. Always 0 if {@code from} and {@code to} are the same.
     */
    public static float inverseLerp(float from, float to, float value) {
        return (from == to) ? 0.0F : ((value - from) / (to - from));
    }

    /**
     * Calculates where the value is between two others: 0 for {@code from} and 1 for {@code to}. The value is the last parameter, unlike in Minecraft's {@code Mth.inverseLerp}, and the result doesn't
     * get limited.
     *
     * @see #inverseLerp(float, float, float)
     */
    public static double inverseLerp(double from, double to, double value) {
        return (from == to) ? 0.0D : ((value - from) / (to - from));
    }

    /**
     * Calculates where the value is between two others: 0 for {@code from} and 1 for {@code to}. The value is the last parameter, unlike in Minecraft's {@code Mth.inverseLerp}, and the result doesn't
     * get limited. This version is the best one for timestamps, for example to get the progress of an animation.
     *
     * @see #inverseLerp(float, float, float)
     */
    public static float inverseLerp(long from, long to, long value) {
        // Subtracting the longs first is important, because timestamps are too big for floats
        return (from == to) ? 0.0F : (float) ((double) (value - from) / (double) (to - from));
    }

    /**
     * Converts a value from one range to another, so 5 in the range 0 to 10 becomes 50 in the range 0 to 100. Values outside of the first range end up outside of the second one.
     */
    public static float remap(float value, float fromMin, float fromMax, float toMin, float toMax) {
        return lerp(toMin, toMax, inverseLerp(fromMin, fromMax, value));
    }

    /**
     * Converts a value from one range to another, so 5 in the range 0 to 10 becomes 50 in the range 0 to 100. Values outside of the first range end up outside of the second one, see
     * {@link #remapClamped(double, double, double, double, double)}.
     */
    public static double remap(double value, double fromMin, double fromMax, double toMin, double toMax) {
        return lerp(toMin, toMax, inverseLerp(fromMin, fromMax, value));
    }

    /**
     * Converts a value from one range to another, so 5 in the range 0 to 10 becomes 50 in the range 0 to 100. Values outside of the first range end up outside of the second one, see
     * {@link #remapClamped(long, long, long, float, float)}. This version is the best one for timestamps.
     */
    public static float remap(long value, long fromMin, long fromMax, float toMin, float toMax) {
        return lerp(toMin, toMax, inverseLerp(fromMin, fromMax, value));
    }

    /**
     * Like {@link #remap(float, float, float, float, float)}, but the result never leaves the second range.
     */
    public static float remapClamped(float value, float fromMin, float fromMax, float toMin, float toMax) {
        return lerp(toMin, toMax, clamp01(inverseLerp(fromMin, fromMax, value)));
    }

    /**
     * Like {@link #remap(double, double, double, double, double)}, but the result never leaves the second range.
     */
    public static double remapClamped(double value, double fromMin, double fromMax, double toMin, double toMax) {
        return lerp(toMin, toMax, clamp01(inverseLerp(fromMin, fromMax, value)));
    }

    /**
     * Like {@link #remap(long, long, long, float, float)}, but the result never leaves the second range.
     */
    public static float remapClamped(long value, long fromMin, long fromMax, float toMin, float toMax) {
        return lerp(toMin, toMax, clamp01(inverseLerp(fromMin, fromMax, value)));
    }

    /**
     * Makes a progress start and end softly. Limits it to 0 to 1 first. See {@link Easing} for more curves.
     */
    public static float smoothstep(float progress) {
        float t = clamp01(progress);
        return t * t * (3.0F - (2.0F * t));
    }

    /**
     * Makes a progress start and end softly. Limits it to 0 to 1 first. See {@link Easing} for more curves.
     */
    public static double smoothstep(double progress) {
        double t = clamp01(progress);
        return t * t * (3.0D - (2.0D * t));
    }

    // ---------------------------------------- Movement Over Time ----------------------------------------

    /**
     * Moves a value softly towards a target, fast at first and then slower and slower. It takes the same time at every frame rate,
     * unlike moving by a fixed share of the distance in every frame.<br>
     * The value gets closer and closer, but it takes long until it is exactly the target. Use {@link #approxEquals(float, float, float)} to stop early.
     *
     * @param rate How fast it moves. After {@code 1 / rate} seconds, about 63% of the distance is done.
     * @param deltaSeconds The time since the last call.
     */
    public static float damp(float current, float target, float rate, float deltaSeconds) {
        float result = (float) damp((double) current, target, rate, deltaSeconds);
        // At high frame rates, the steps near the target get too small for floats, and the value would get stuck before it
        return ((result == current) && ((rate * deltaSeconds) > 0.0F)) ? Math.nextAfter(current, target) : result;
    }

    /**
     * Moves a value softly towards a target, fast at first and then slower and slower. It takes the same time at every frame rate, see {@link #damp(float, float, float, float)}.
     *
     * @param rate How fast it moves. After {@code 1 / rate} seconds, about 63% of the distance is done.
     * @param deltaSeconds The time since the last call.
     */
    public static double damp(double current, double target, double rate, double deltaSeconds) {
        double decay = rate * deltaSeconds;
        return (decay > 0.0D) ? (target + (current - target) * Math.exp(-decay)) : current;
    }

    /**
     * Moves a value towards a target with a constant speed, without going past it.
     *
     * @param maxStep How far the value can move in this call. It doesn't move if this is 0 or negative.
     */
    public static float approach(float current, float target, float maxStep) {
        float step = Math.max(maxStep, 0.0F);
        return (current < target) ? Math.min(current + step, target) : Math.max(current - step, target);
    }

    /**
     * Moves a value towards a target with a constant speed, without going past it.
     *
     * @param maxStep How far the value can move in this call. It doesn't move if this is 0 or negative.
     */
    public static double approach(double current, double target, double maxStep) {
        double step = Math.max(maxStep, 0.0D);
        return (current < target) ? Math.min(current + step, target) : Math.max(current - step, target);
    }

    /**
     * Moves a value towards a target with a constant speed, without going past it.
     *
     * @param maxStep How far the value can move in this call. It doesn't move if this is 0 or negative.
     */
    public static int approach(int current, int target, int maxStep) {
        return (int) approach((long) current, target, maxStep);
    }

    /**
     * Moves a value towards a target with a constant speed, without going past it.
     *
     * @param maxStep How far the value can move in this call. It doesn't move if this is 0 or negative.
     */
    public static long approach(long current, long target, long maxStep) {
        long step = Math.max(maxStep, 0L);
        // Checking the distance first makes sure that adding the step can't overflow
        if (approxEquals(current, target, step)) return target;
        return (current < target) ? (current + step) : (current - step);
    }

    // ---------------------------------------- Angles ----------------------------------------

    /**
     * @return The same angle in the range of -180 (inclusive) to 180 (exclusive) degrees.
     */
    public static float wrapDegrees(float degrees) {
        // Adding 0 turns -0 into 0
        if ((degrees >= -180.0F) && (degrees < 180.0F)) return degrees + 0.0F;
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) return wrapped - 360.0F;
        return (wrapped < -180.0F) ? (wrapped + 360.0F) : (wrapped + 0.0F);
    }

    /**
     * @return The same angle in the range of -180 (inclusive) to 180 (exclusive) degrees.
     */
    public static double wrapDegrees(double degrees) {
        // Adding 0 turns -0 into 0
        if ((degrees >= -180.0D) && (degrees < 180.0D)) return degrees + 0.0D;
        double wrapped = degrees % 360.0D;
        if (wrapped >= 180.0D) return wrapped - 360.0D;
        return (wrapped < -180.0D) ? (wrapped + 360.0D) : (wrapped + 0.0D);
    }

    /**
     * @return The same angle in the range of 0 (inclusive) to 360 (exclusive) degrees.
     */
    public static float normalizeDegrees(float degrees) {
        // Adding 0 turns -0 into 0
        if ((degrees >= 0.0F) && (degrees < 360.0F)) return degrees + 0.0F;
        float wrapped = degrees % 360.0F;
        if (wrapped < 0.0F) wrapped += 360.0F;
        // Very small negative angles get rounded to exactly 360
        return (wrapped >= 360.0F) ? 0.0F : (wrapped + 0.0F);
    }

    /**
     * @return The same angle in the range of 0 (inclusive) to 360 (exclusive) degrees.
     */
    public static double normalizeDegrees(double degrees) {
        // Adding 0 turns -0 into 0
        if ((degrees >= 0.0D) && (degrees < 360.0D)) return degrees + 0.0D;
        double wrapped = degrees % 360.0D;
        if (wrapped < 0.0D) wrapped += 360.0D;
        // Very small negative angles get rounded to exactly 360
        return (wrapped >= 360.0D) ? 0.0D : (wrapped + 0.0D);
    }

    /**
     * @return How many degrees to turn to get from one angle to the other on the shortest way. Negative if that is backwards, and -180 if both ways are equally long.
     */
    public static float angleDifference(float fromDegrees, float toDegrees) {
        return wrapDegrees(toDegrees - fromDegrees);
    }

    /**
     * @return How many degrees to turn to get from one angle to the other on the shortest way. Negative if that is backwards, and -180 if both ways are equally long.
     */
    public static double angleDifference(double fromDegrees, double toDegrees) {
        return wrapDegrees(toDegrees - fromDegrees);
    }

    /**
     * Like {@link #lerp(float, float, float)}, but turns on the shortest way, so from 350 to 10 degrees it goes through 360 and not back through 180.
     *
     * @return The angle in degrees. It can be outside of 0 to 360, see {@link #normalizeDegrees(float)}.
     */
    public static float lerpAngle(float fromDegrees, float toDegrees, float progress) {
        return fromDegrees + (angleDifference(fromDegrees, toDegrees) * progress);
    }

    /**
     * Like {@link #lerp(double, double, double)}, but turns on the shortest way, so from 350 to 10 degrees it goes through 360 and not back through 180.
     *
     * @return The angle in degrees. It can be outside of 0 to 360, see {@link #normalizeDegrees(double)}.
     */
    public static double lerpAngle(double fromDegrees, double toDegrees, double progress) {
        return fromDegrees + (angleDifference(fromDegrees, toDegrees) * progress);
    }

    /**
     * Like {@link #approach(float, float, float)}, but turns on the shortest way.
     *
     * @return The angle in degrees. It can be outside of 0 to 360, see {@link #normalizeDegrees(float)}.
     */
    public static float approachAngle(float currentDegrees, float targetDegrees, float maxStep) {
        return approach(currentDegrees, currentDegrees + angleDifference(currentDegrees, targetDegrees), maxStep);
    }

    /**
     * Like {@link #approach(double, double, double)}, but turns on the shortest way.
     *
     * @return The angle in degrees. It can be outside of 0 to 360, see {@link #normalizeDegrees(double)}.
     */
    public static double approachAngle(double currentDegrees, double targetDegrees, double maxStep) {
        return approach(currentDegrees, currentDegrees + angleDifference(currentDegrees, targetDegrees), maxStep);
    }

}
