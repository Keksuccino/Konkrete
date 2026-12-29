package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Everything that can happen with the numbers of a {@link MathExpression}: its operators and functions.
 */
enum MathOperation {

    ADD(2, 1),
    SUBTRACT(2, 1),
    MULTIPLY(2, 2),
    DIVIDE(2, 2),
    /** The rest of a division, with the sign of the first number, so {@code -7 % 3} is -1. */
    MODULO(2, 2),
    /** A multiplication without a sign in the value of a function without brackets, like in {@code sin 2pi}. Everywhere else, these are a normal {@link #MULTIPLY}. */
    MULTIPLY_IN_FUNCTION(2, 4),
    /** Gets calculated after {@link #POWER}, so {@code -2^2} is -4. */
    NEGATE(1, 5),
    /** The only operator that starts at the right, so {@code 2^3^2} is {@code 2^9}. */
    POWER(2, 6),
    SIN("sin", 1),
    COS("cos", 1),
    TAN("tan", 1),
    COT("cot", 1),
    ASIN("asin", 1),
    ACOS("acos", 1),
    ATAN("atan", 1),
    SINH("sinh", 1),
    COSH("cosh", 1),
    TANH("tanh", 1),
    ABS("abs", 1),
    SIGNUM("signum", 1),
    CEIL("ceil", 1),
    FLOOR("floor", 1),
    SQRT("sqrt", 1),
    CBRT("cbrt", 1),
    EXP("exp", 1),
    EXPM1("expm1", 1),
    /** The natural logarithm, like in most programming languages. */
    LOG("log", 1),
    LOG2("log2", 1),
    LOG10("log10", 1),
    LOG1P("log1p", 1),
    POW("pow", 2);

    private static final Map<String, MathOperation> FUNCTIONS = new HashMap<>();
    private static final double LOG_OF_2 = Math.log(2.0D);

    static {
        for (MathOperation operation : values()) {
            if (operation.functionName != null) FUNCTIONS.put(operation.functionName, operation);
        }
    }

    /** NULL for operators. */
    @Nullable
    final String functionName;
    final int operands;
    /** Higher ones get calculated first. */
    private final int precedence;

    MathOperation(int operands, int precedence) {
        this.functionName = null;
        this.operands = operands;
        this.precedence = precedence;
    }

    MathOperation(@NotNull String functionName, int operands) {
        this.functionName = functionName;
        this.operands = operands;
        // Only matters without brackets. The value of a function has powers and multiplications without a sign, but no other operators.
        this.precedence = 3;
    }

    @Nullable
    static MathOperation getFunction(@NotNull String name) {
        return FUNCTIONS.get(name);
    }

    boolean isFunction() {
        return this.functionName != null;
    }

    /**
     * @param next An operator between two values.
     * @return If this one gets calculated before the next one, for example the first one in {@code 2*3+1}.
     */
    boolean comesBefore(@NotNull MathOperation next) {
        return (this.precedence > next.precedence) || ((this.precedence == next.precedence) && (next != POWER));
    }

    /**
     * @param second Only gets used by operations with two operands.
     * @throws ArithmeticException When dividing by 0.
     */
    double apply(double first, double second) {
        return switch (this) {
            case ADD -> first + second;
            case SUBTRACT -> first - second;
            case MULTIPLY, MULTIPLY_IN_FUNCTION -> first * second;
            case DIVIDE -> first / requireDivisor(second);
            case MODULO -> first % requireDivisor(second);
            case NEGATE -> -first;
            case POWER, POW -> Math.pow(first, second);
            case SIN -> Math.sin(first);
            case COS -> Math.cos(first);
            case TAN -> Math.tan(first);
            case COT -> 1.0D / requireDivisor(Math.tan(first));
            case ASIN -> Math.asin(first);
            case ACOS -> Math.acos(first);
            case ATAN -> Math.atan(first);
            case SINH -> Math.sinh(first);
            case COSH -> Math.cosh(first);
            case TANH -> Math.tanh(first);
            case ABS -> Math.abs(first);
            case SIGNUM -> Math.signum(first);
            case CEIL -> Math.ceil(first);
            case FLOOR -> Math.floor(first);
            case SQRT -> Math.sqrt(first);
            case CBRT -> Math.cbrt(first);
            case EXP -> Math.exp(first);
            case EXPM1 -> Math.expm1(first);
            case LOG -> Math.log(first);
            case LOG2 -> log2(first);
            case LOG10 -> Math.log10(first);
            case LOG1P -> Math.log1p(first);
        };
    }

    private static double requireDivisor(double divisor) {
        if (divisor == 0.0D) throw new ArithmeticException("Can't divide by 0");
        return divisor;
    }

    private static double log2(double value) {
        double result = Math.log(value) / LOG_OF_2;
        // The division gets rounded, so the result for some powers of 2 isn't a whole number, for example 29.000000000000004 for 2^29
        double exponent = Math.rint(result);
        return (Math.scalb(1.0D, (int) exponent) == value) ? exponent : result;
    }

}
