package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Everything that can happen with the numbers of a {@link MathExpression}: its operators and functions.
 *
 * <p>Texts of users depend on the exact results, also in strange cases like {@code log2(8)}, which is calculated from two logarithms, and dividing by 0, which is an error instead of infinity.</p>
 */
enum MathOperation {

    ADD(2, 1),
    SUBTRACT(2, 1),
    MULTIPLY(2, 2),
    DIVIDE(2, 2),
    MODULO(2, 2),
    /** Comes after {@link #POWER}, so {@code -2^2} is -4. */
    NEGATE(1, 3),
    /** The plus in front of a number, which does nothing. */
    PLUS_SIGN(1, 3),
    /** The only operator that starts at the right, so {@code 2^3^2} is {@code 2^9}. */
    POWER(2, 4),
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
    LOG("log", 1),
    LOG2("log2", 1),
    LOG10("log10", 1),
    LOG1P("log1p", 1),
    POW("pow", 2);

    private static final Map<String, MathOperation> FUNCTIONS = new HashMap<>();

    static {
        for (MathOperation operation : values()) {
            if (operation.functionName != null) FUNCTIONS.put(operation.functionName, operation);
        }
    }

    /** NULL for operators. */
    @Nullable
    private final String functionName;
    final int operands;
    /** Higher ones get calculated first. Not used for functions. */
    private final int precedence;

    MathOperation(int operands, int precedence) {
        this.functionName = null;
        this.operands = operands;
        this.precedence = precedence;
    }

    MathOperation(@NotNull String functionName, int operands) {
        this.functionName = functionName;
        this.operands = operands;
        this.precedence = 0;
    }

    @Nullable
    static MathOperation getFunction(@NotNull String name) {
        return FUNCTIONS.get(name);
    }

    boolean isFunction() {
        return this.functionName != null;
    }

    /**
     * @return If this operator gets calculated before the next one, for example the first one in {@code 2*3+1}. Functions never do, because one without brackets takes everything behind it.
     */
    boolean comesBefore(@NotNull MathOperation next) {
        // A sign always belongs to the number behind it, so nothing in front of it can be complete yet
        if (this.isFunction() || (next.operands == 1)) return false;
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
            case MULTIPLY -> first * second;
            case DIVIDE -> first / requireDivisor(second);
            case MODULO -> first % requireDivisor(second);
            case NEGATE -> -first;
            case PLUS_SIGN -> first;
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
            // Unlike with Math.signum, NaN and -0 become 0
            case SIGNUM -> (first > 0.0D) ? 1.0D : ((first < 0.0D) ? -1.0D : 0.0D);
            case CEIL -> Math.ceil(first);
            case FLOOR -> Math.floor(first);
            case SQRT -> Math.sqrt(first);
            case CBRT -> Math.cbrt(first);
            case EXP -> Math.exp(first);
            case EXPM1 -> Math.expm1(first);
            case LOG -> Math.log(first);
            case LOG2 -> Math.log(first) / Math.log(2.0D);
            case LOG10 -> Math.log10(first);
            case LOG1P -> Math.log1p(first);
        };
    }

    private static double requireDivisor(double divisor) {
        if (divisor == 0.0D) throw new ArithmeticException("Can't divide by 0");
        return divisor;
    }

}
