package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;

/**
 * Calculates expressions that people write as text, like {@code 2 * (3 + 4)^2}.
 *
 * <pre>{@code
 * double result = MathExpression.parse("5 * 3 + 1").evaluate();
 * // Parse expressions with variables once, and then evaluate them as often as needed
 * private static final MathExpression CURVE = MathExpression.parse("sin(x * pi) * strength", "x", "strength");
 * double value = CURVE.evaluate(0.5D, 10.0D);
 * }</pre>
 *
 * <ul>
 *     <li><b>Operators:</b> {@code + - * / % ^}, in the order everyone knows from school. {@code %} is the rest of a division, {@code -2^2} is -4, and {@code 2^3^2} is {@code 2^9}.</li>
 *     <li><b>Brackets:</b> {@code ()}, {@code []} and {@code {}} do the same, but every bracket has to get closed by one of the same kind.</li>
 *     <li><b>Multiplications without a sign:</b> The {@code *} is optional in things like {@code 2pi} and {@code 2(3 + 1)}, but not between two numbers. It makes no difference, so {@code 1/2pi} is {@code 1/2*pi}.</li>
 *     <li><b>Functions:</b> {@code sin}, {@code cos}, {@code tan}, {@code cot}, {@code asin}, {@code acos}, {@code atan}, {@code sinh}, {@code cosh}, {@code tanh} (all with radians), {@code abs}, {@code signum},
 *     {@code ceil}, {@code floor}, {@code sqrt}, {@code cbrt}, {@code exp}, {@code expm1}, {@code log}, {@code log2}, {@code log10}, {@code log1p} and {@code pow(base, exponent)}.
 *     {@code log} is the natural logarithm, like in most programming languages.</li>
 *     <li><b>Functions without brackets:</b> Functions with one value also work like {@code sin 1}. They take the next value with its sign, its powers and all multiplications without a {@code *}, up to the next function.
 *     So {@code sin 1 + 2} is {@code sin(1) + 2}, {@code sin 2pi} is {@code sin(2pi)}, {@code sin -2^2} is {@code sin(-(2^2))}, and {@code sin 2 cos 3} is {@code sin(2) * cos(3)}.</li>
 *     <li><b>Constants:</b> {@code pi} or {@code π}, {@code e}, and the golden ratio {@code φ}.</li>
 *     <li><b>Names:</b> Functions, constants and variables are always whole words, so {@code pie} and {@code Pi} are unknown names. Numbers can be directly in front of them, but not behind them.</li>
 *     <li><b>Numbers:</b> Like {@code 5}, {@code 1.5}, {@code .5} and {@code 2e3}, which is 2000. Without digits behind it, the {@code e} is the constant. Decimal numbers need a dot, because commas only separate the values of functions.</li>
 *     <li><b>Whitespace:</b> Allowed everywhere, except inside of numbers and names.</li>
 * </ul>
 *
 * <p>Works in every thread. The length and the number of nested brackets have no limit, because parsing uses no recursion and takes the same time for every character.</p>
 */
public final class MathExpression {

    private static final MathOperation[] OPERATIONS = MathOperation.values();

    /**
     * The expression in postfix order (also called reverse Polish notation), where every operation comes after its values: {@code 2 * (3 + 4)} becomes {@code 2 3 4 + *}. {@link #calculate} goes
     * through it once from left to right. It puts values on a stack, and an operation replaces the last one or two values of the stack with its result.
     *
     * <p>A step of 0 or more is an operation, and its number is the index in {@link #OPERATIONS}. A negative step is a value, and {@code ~step} is its index: first come all variables, and after them
     * all {@link #numbers}.</p>
     */
    private final int[] steps;
    private final double[] numbers;
    private final int variableCount;
    /** How many values are on the stack at once at most. */
    private final int stackSize;
    /** The result never changes without variables, so it only gets calculated once. */
    private final boolean constant;
    private final double constantResult;

    MathExpression(int @NotNull [] steps, double @NotNull [] numbers, int variableCount, int stackSize) {
        this.steps = steps;
        this.numbers = numbers;
        this.variableCount = variableCount;
        this.stackSize = stackSize;
        boolean calculated = false;
        double result = 0.0D;
        if (variableCount == 0) {
            try {
                result = this.calculate();
                calculated = true;
            } catch (ArithmeticException ignored) {
                // Evaluating it throws the exception again
            }
        }
        this.constant = calculated;
        this.constantResult = result;
    }

    /**
     * Reads an expression, so {@link #evaluate(double...)} can calculate it. See {@link MathExpression} for everything it can contain. For text from users, always catch the exception, and also the
     * {@link ArithmeticException} of {@code evaluate}.
     *
     * @param variables The names of all variables the expression can use. They can have letters, digits, {@code _} and {@code .}, but can't start with a digit or dot, and can't be the name of a
     *                  function or constant.
     * @throws IllegalArgumentException If the expression or the name of a variable isn't valid. The message says what's wrong, and at which character of the expression.
     */
    @NotNull
    public static MathExpression parse(@NotNull String expression, @NotNull String... variables) {
        return new MathExpressionParser(expression, variables).parse();
    }

    /**
     * Calculates the result with these values for the variables. Without variables, it only returns the result that already got calculated while parsing.
     *
     * @param variables The values of all variables, in the order {@link #parse(String, String...)} got their names.
     * @return Can be infinite or {@code NaN}, for example for {@code log(0)} and {@code sqrt(-1)}, but never is {@code -0.0}.
     * @throws IllegalArgumentException If there are more or fewer values than variables.
     * @throws ArithmeticException If the expression divides by 0, also with {@code %} and in {@code cot(0)}.
     */
    public double evaluate(double @NotNull ... variables) {
        if (variables.length != this.variableCount) throw new IllegalArgumentException("The expression needs " + this.variableCount + " variables, but got " + variables.length);
        return this.constant ? this.constantResult : this.calculate(variables);
    }

    private double calculate(double @NotNull ... variables) {
        double[] stack = new double[this.stackSize];
        int top = -1;
        for (int step : this.steps) {
            if (step < 0) {
                int index = ~step;
                stack[++top] = (index < this.variableCount) ? variables[index] : this.numbers[index - this.variableCount];
                continue;
            }
            MathOperation operation = OPERATIONS[step];
            if (operation.operands == 2) {
                top--;
                stack[top] = operation.apply(stack[top], stack[top + 1]);
            } else {
                stack[top] = operation.apply(stack[top], 0.0D);
            }
        }
        // Turns -0 into 0 and changes nothing else. Nobody expects a -0, for example as the result of 0 * -1.
        return stack[0] + 0.0D;
    }

}
