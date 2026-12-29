package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.math.MathExpression;
import de.keksuccino.persephone.math.MathUtils;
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

/**
 * Calculates a {@link MathExpression}.
 */
public final class CalculatorPlaceholder extends BuiltInPlaceholder {

    private static final Parameter EXPRESSION = Parameter.builder("expression", ParameterType.MATH_EXPRESSION).defaultValue("2 + 1 - 10").build();
    private static final Parameter DECIMAL = Parameter.builder("decimal", ParameterType.BOOLEAN).defaultValue("true").optional().build();

    /** Most expressions stay the same for a long time, also the ones with placeholders in them. */
    private final BoundedConcurrentCache<String, Result> results = new BoundedConcurrentCache<>(1024, 524_288L, (expression, result) -> 128L + expression.length());

    public CalculatorPlaceholder() {
        super("calc", Category.ADVANCED, PlaceholderAvailability.EVERYWHERE, EXPRESSION, DECIMAL);
    }

    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String expression = dps.getValue(EXPRESSION);
        if (expression == null) return this.fail(dps, "The expression is missing");
        Result result = this.results.get(expression);
        if (result == null) {
            result = Result.of(expression);
            this.results.put(expression, result);
        }
        if (result.problem() != null) return this.fail(dps, result.problem());
        return dps.getBoolean(DECIMAL) ? result.decimalNumber() : result.wholeNumber();
    }

    /**
     * @param problem NULL if the expression is valid. Everything else is NULL otherwise.
     */
    private record Result(@Nullable String decimalNumber, @Nullable String wholeNumber, @Nullable String problem) {

        @NotNull
        private static Result of(@NotNull String expression) {
            try {
                double result = MathExpression.parse(expression).evaluate();
                return new Result(toPlainText(result), Long.toString(Math.round(result)), null);
            } catch (IllegalArgumentException | ArithmeticException ex) {
                return new Result(null, null, "The expression can't get calculated, " + ex.getMessage());
            }
        }

        /**
         * Only replaces the scientific notation, which {@link Double#toString(double)} uses for very big and very small numbers. All others have to stay exactly as Java writes them, also with the
         * {@code .0} of whole numbers, because texts of users can compare them.
         */
        @NotNull
        private static String toPlainText(double result) {
            String text = Double.toString(result);
            if (text.indexOf('E') < 0) return text;
            // Whole numbers that fit into a long get the same digits as the rounded result. The exact digits of bigger ones look wrong, like 99999999999999991611392 for 1.0E23, so they keep the digits from Java.
            return (Math.abs(result) < 0x1p63) ? MathUtils.formatDecimal(result, Integer.MAX_VALUE) : new BigDecimal(text).toPlainString();
        }

    }

}
