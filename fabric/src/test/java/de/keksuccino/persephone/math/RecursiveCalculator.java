package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

/**
 * A second way to calculate expressions, to compare the results of {@link MathExpression} with. It has one method for every step of the order of operations, so it's easy to see that it follows the rules,
 * but it needs recursion, and the expression already has to be split into its parts.
 */
final class RecursiveCalculator {

    static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "e", Math.E);
    static final Map<String, DoubleUnaryOperator> FUNCTIONS = Map.of("sin", Math::sin, "cos", Math::cos, "sqrt", Math::sqrt, "abs", Math::abs, "floor", Math::floor, "signum", Math::signum, "exp", Math::exp);
    private static final Map<String, String> BRACKETS = Map.of("(", ")", "[", "]", "{", "}");

    private final List<String> parts;
    private int index = 0;
    private boolean dividedByZero = false;

    private RecursiveCalculator(@NotNull List<String> parts) {
        this.parts = parts;
    }

    /**
     * @throws IllegalArgumentException If the expression isn't valid.
     * @throws ArithmeticException If it's valid, but divides by 0.
     */
    static double calculate(@NotNull List<String> parts) {
        RecursiveCalculator calculator = new RecursiveCalculator(parts);
        double result = calculator.sum();
        if (calculator.index < parts.size()) throw new IllegalArgumentException();
        if (calculator.dividedByZero) throw new ArithmeticException();
        return (result == 0.0D) ? 0.0D : result;
    }

    private double sum() {
        double result = this.product();
        while (true) {
            if (this.skip("+")) {
                result += this.product();
            } else if (this.skip("-")) {
                result -= this.product();
            } else {
                return result;
            }
        }
    }

    private double product() {
        double result = this.signedPower();
        while (true) {
            if (this.skip("*")) {
                result *= this.signedPower();
            } else if (this.skip("/")) {
                result /= this.divisor();
            } else if (this.skip("%")) {
                result %= this.divisor();
            } else if (this.isValueNext()) {
                result *= this.power();
            } else {
                return result;
            }
        }
    }

    private double divisor() {
        double divisor = this.signedPower();
        if (divisor == 0.0D) this.dividedByZero = true;
        return divisor;
    }

    private double signedPower() {
        if (this.skip("-")) return -this.signedPower();
        return this.skip("+") ? this.signedPower() : this.power();
    }

    private double power() {
        double base = this.value();
        return this.skip("^") ? Math.pow(base, this.signedPower()) : base;
    }

    private double value() {
        String part = this.peek();
        this.index++;
        if (isNumber(part)) return Double.parseDouble(part);
        if (CONSTANTS.containsKey(part)) return CONSTANTS.get(part);
        if (BRACKETS.containsKey(part)) return this.lastValueInBrackets(part);
        String bracket = this.peek();
        if (part.equals("pow")) {
            if (!BRACKETS.containsKey(bracket)) throw new IllegalArgumentException();
            this.index++;
            double base = this.sum();
            if (!this.skip(",")) throw new IllegalArgumentException();
            return Math.pow(base, this.lastValueInBrackets(bracket));
        }
        DoubleUnaryOperator function = FUNCTIONS.get(part);
        if (function == null) throw new IllegalArgumentException();
        if (BRACKETS.containsKey(bracket)) {
            this.index++;
            return function.applyAsDouble(this.lastValueInBrackets(bracket));
        }
        double value = this.signedPower();
        while (this.isValueNext() && !this.isFunctionNext()) value *= this.power();
        return function.applyAsDouble(value);
    }

    private double lastValueInBrackets(@NotNull String openingBracket) {
        double value = this.sum();
        if (!this.skip(BRACKETS.get(openingBracket))) throw new IllegalArgumentException();
        return value;
    }

    private boolean isValueNext() {
        String part = this.peek();
        if (!isNumber(part)) return CONSTANTS.containsKey(part) || BRACKETS.containsKey(part) || this.isFunctionNext();
        // Two numbers next to each other
        if (isNumber(this.parts.get(this.index - 1))) throw new IllegalArgumentException();
        return true;
    }

    private boolean isFunctionNext() {
        return FUNCTIONS.containsKey(this.peek()) || this.peek().equals("pow");
    }

    /**
     * @return An empty text at the end.
     */
    @NotNull
    private String peek() {
        return (this.index < this.parts.size()) ? this.parts.get(this.index) : "";
    }

    private boolean skip(@NotNull String part) {
        boolean found = this.peek().equals(part);
        if (found) this.index++;
        return found;
    }

    static boolean isNumber(@NotNull String part) {
        return !part.isEmpty() && (Character.isDigit(part.charAt(0)) || (part.charAt(0) == '.'));
    }

}
