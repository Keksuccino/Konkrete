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
 *     <li><b>Operators:</b> {@code + - * / % ^}, and brackets, where {@code ()}, {@code []} and {@code {}} are the same. The {@code *} is optional in things like {@code 2pi} and {@code 2(3 + 1)}.</li>
 *     <li><b>Functions:</b> {@code sin}, {@code cos}, {@code tan}, {@code cot}, {@code asin}, {@code acos}, {@code atan}, {@code sinh}, {@code cosh}, {@code tanh} (all with radians), {@code abs}, {@code signum},
 *     {@code ceil}, {@code floor}, {@code sqrt}, {@code cbrt}, {@code exp}, {@code expm1}, {@code log} (the natural one), {@code log2}, {@code log10}, {@code log1p} and {@code pow(base, exponent)}.
 *     Without brackets, a function takes everything behind it: {@code sin 1 + 2} is {@code sin(1 + 2)}.</li>
 *     <li><b>Constants:</b> {@code pi} or {@code π}, {@code e}, and {@code φ}.</li>
 *     <li><b>Numbers:</b> Always with a dot, like {@code 1.5}, {@code .5} and {@code 2e3}. Commas only separate the values of functions.</li>
 * </ul>
 *
 * <p>Works in every thread. The length and the number of nested brackets have no limit, because parsing uses no recursion and takes the same time for every character.</p>
 */
public final class MathExpression {

    private static final MathOperation[] OPERATIONS = MathOperation.values();

    /** What to do, in this order. Numbers from 0 are indexes of {@link #OPERATIONS}. Negative ones put {@code ~step} on the stack, which is the index of a variable, or the one of a number after all variables. */
    private final int[] steps;
    private final double[] numbers;
    private final int variableCount;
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
     * @param variables The names of all variables the expression can use. They can have letters, digits, {@code _} and {@code .}, but can't start with a digit or dot, and can't be the name of a function or constant.
     * @throws IllegalArgumentException If the expression or the name of a variable isn't valid.
     */
    @NotNull
    public static MathExpression parse(@NotNull String expression, @NotNull String... variables) {
        return new MathExpressionParser(expression, variables).parse();
    }

    /**
     * Without variables, this only returns the result that already got calculated while parsing.
     *
     * @param variables The values of all variables, in the order {@link #parse(String, String...)} got their names.
     * @return Can be infinite or {@code NaN}, for example for {@code sqrt(-1)}.
     * @throws ArithmeticException If the expression divides by 0.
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
        return stack[0];
    }

}
