package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.BoundedConcurrentCache;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Optional;

/**
 * Writes a number in another base, like {@code FF} instead of {@code 255}. Whole numbers are exact and can have any length. Decimal places get calculated with 50 digits, and the result has up to 16 of them.
 */
public final class NumberBaseConvertPlaceholder extends BuiltInPlaceholder {

    /** Not a number parameter, because other bases also have letters. */
    private static final Parameter INPUT = Parameter.builder("input", ParameterType.TEXT).validator(input -> !input.isBlank()).defaultValue("67").build();
    private static final Parameter FROM_BASE = Parameter.builder("from_base", ParameterType.INTEGER).range(Character.MIN_RADIX, Character.MAX_RADIX).defaultValue("10").optional().build();
    /** Not optional, because its default value only is a useful start for new placeholders. Without a value, {@link #DEFAULT_BASE} gets used, like for all bases. */
    private static final Parameter TO_BASE = Parameter.builder("to_base", ParameterType.INTEGER).range(Character.MIN_RADIX, Character.MAX_RADIX).defaultValue("2").build();
    /** The base that people normally write numbers in. */
    private static final int DEFAULT_BASE = 10;
    private static final int MAX_DECIMAL_PLACES = 16;
    private static final MathContext PRECISION = new MathContext(50, RoundingMode.HALF_UP);
    /** Everything smaller only is a rounding error. */
    private static final BigDecimal SMALLEST_REST = new BigDecimal("1E-30");

    private final BoundedConcurrentCache<Conversion, Optional<String>> results = new BoundedConcurrentCache<>(256, 262_144L, (conversion, result) -> 128L + conversion.input().length() + result.map(String::length).orElse(0));

    public NumberBaseConvertPlaceholder() {
        super("number_base_convert", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, INPUT, FROM_BASE, TO_BASE);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String input = dps.getValue(INPUT);
        if ((input == null) || input.isBlank()) return this.fail(dps, "The number is missing");
        Conversion conversion = new Conversion(input.trim(), this.parseBase(dps, FROM_BASE), this.parseBase(dps, TO_BASE));
        Optional<String> result = this.results.get(conversion);
        if (result == null) {
            result = Optional.ofNullable(convert(conversion));
            this.results.put(conversion, result);
        }
        return result.isPresent() ? result.get() : this.fail(dps, "This isn't a valid number in base " + conversion.fromBase());
    }

    /**
     * @return {@link #DEFAULT_BASE} if the base is missing or invalid, and never the default value of the parameter.
     */
    private int parseBase(@NotNull DeserializedPlaceholderString dps, @NotNull Parameter parameter) {
        String text = dps.getValue(parameter);
        if ((text == null) || text.isBlank()) return DEFAULT_BASE;
        Integer base = dps.tryGetInt(parameter);
        if ((base != null) && parameter.isInRange(base)) return base;
        this.logProblem(dps, "The base has to be a number from " + Character.MIN_RADIX + " to " + Character.MAX_RADIX + ", so " + DEFAULT_BASE + " gets used instead of '" + text + "'", null);
        return DEFAULT_BASE;
    }

    /**
     * @return NULL if the input isn't a valid number.
     */
    @Nullable
    private static String convert(@NotNull Conversion conversion) {
        String input = conversion.input();
        boolean negative = input.startsWith("-");
        String digits = ((negative || input.startsWith("+")) ? input.substring(1) : input).trim();
        int point = digits.indexOf('.');
        String wholeDigits = (point >= 0) ? digits.substring(0, point) : digits;
        String decimalPlaces = (point >= 0) ? digits.substring(point + 1) : "";
        if (digits.isEmpty() || !hasOnlyDigits(wholeDigits, conversion.fromBase()) || !hasOnlyDigits(decimalPlaces, conversion.fromBase())) return null;
        BigDecimal number = new BigDecimal(wholeDigits.isEmpty() ? BigInteger.ZERO : new BigInteger(wholeDigits, conversion.fromBase())).add(parseDecimalPlaces(decimalPlaces, conversion.fromBase()));
        if (number.signum() == 0) return "0";
        BigInteger wholeNumber = number.toBigInteger();
        String result = wholeNumber.toString(conversion.toBase()).toUpperCase(Locale.ROOT);
        String newDecimalPlaces = formatDecimalPlaces(number.subtract(new BigDecimal(wholeNumber)), conversion.toBase());
        if (!newDecimalPlaces.isEmpty()) result += "." + newDecimalPlaces;
        return negative ? ("-" + result) : result;
    }

    private static boolean hasOnlyDigits(@NotNull String text, int base) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.digit(text.charAt(i), base) < 0) return false;
        }
        return true;
    }

    @NotNull
    private static BigDecimal parseDecimalPlaces(@NotNull String digits, int base) {
        BigDecimal exactBase = BigDecimal.valueOf(base);
        BigDecimal divisor = exactBase;
        BigDecimal result = BigDecimal.ZERO;
        for (int i = 0; i < digits.length(); i++) {
            int digit = Character.digit(digits.charAt(i), base);
            if (digit != 0) result = result.add(BigDecimal.valueOf(digit).divide(divisor, PRECISION), PRECISION);
            divisor = divisor.multiply(exactBase, PRECISION);
        }
        return result;
    }

    @NotNull
    private static String formatDecimalPlaces(@NotNull BigDecimal number, int base) {
        StringBuilder digits = new StringBuilder();
        BigDecimal exactBase = BigDecimal.valueOf(base);
        BigDecimal rest = number;
        while ((rest.signum() > 0) && (digits.length() < MAX_DECIMAL_PLACES)) {
            rest = rest.multiply(exactBase, PRECISION);
            // Rounding can turn the rest into exactly the base
            int digit = Math.min(rest.intValue(), base - 1);
            digits.append(Character.toUpperCase(Character.forDigit(digit, base)));
            rest = rest.subtract(BigDecimal.valueOf(digit), PRECISION);
            if (rest.compareTo(BigDecimal.ONE) >= 0) rest = rest.remainder(BigDecimal.ONE);
            if (rest.compareTo(SMALLEST_REST) < 0) break;
        }
        return digits.toString();
    }

    private record Conversion(@NotNull String input, int fromBase, int toBase) {
    }

}
