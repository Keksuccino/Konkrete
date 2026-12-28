package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the text of a {@link MathExpression} once from left to right. Numbers and variables become steps right away. Operators, functions and opening brackets wait until everything they need is there.
 *
 * <p>Texts of users depend on what counts as valid, so be careful with changes. A few things look like mistakes, but have to stay: all kinds of brackets close each other, a sign directly behind a function
 * isn't allowed ({@code sin -1}), and {@code 2e} is {@code 2*e}, while {@code 2e3} is 2000.</p>
 */
final class MathExpressionParser {

    private static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "π", Math.PI, "e", Math.E, "φ", 1.61803398874D);

    private final String text;
    private final Map<String, Integer> variables = new HashMap<>();
    private final int maxNameLength;
    private final Deque<Waiting> waiting = new ArrayDeque<>();
    private int position = 0;
    private Part previous = Part.START;
    private int[] steps = new int[16];
    private int stepCount = 0;
    private double[] numbers = new double[8];
    private int numberCount = 0;
    /** How many numbers are on the stack after all steps so far. */
    private int stackSize = 0;
    private int maxStackSize = 0;

    MathExpressionParser(@NotNull String expression, @NotNull String... variables) {
        this.text = expression.trim();
        // The longest function
        int longestName = "signum".length();
        for (String variable : variables) {
            if (!isValidName(variable) || (MathOperation.getFunction(variable) != null) || CONSTANTS.containsKey(variable)) throw new IllegalArgumentException("Not a valid name for a variable: " + variable);
            if (this.variables.putIfAbsent(variable, this.variables.size()) != null) throw new IllegalArgumentException("There are two variables with the same name: " + variable);
            longestName = Math.max(longestName, variable.length());
        }
        this.maxNameLength = longestName;
    }

    @NotNull
    MathExpression parse() {
        while (this.position < this.text.length()) {
            this.readPart();
        }
        while (!this.waiting.isEmpty()) {
            Waiting last = this.waiting.pop();
            if (last.operation() == null) throw this.fail("A bracket never gets closed");
            this.addOperation(last.operation());
        }
        if (this.stackSize != 1) throw this.fail((this.stackSize == 0) ? "There is nothing to calculate" : "There are values that don't belong to anything");
        return new MathExpression(Arrays.copyOf(this.steps, this.stepCount), Arrays.copyOf(this.numbers, this.numberCount), this.variables.size(), this.maxStackSize);
    }

    // ---------------------------------------- Reading ----------------------------------------

    private void readPart() {
        while (Character.isWhitespace(this.text.charAt(this.position))) {
            if (++this.position == this.text.length()) throw this.fail("There is whitespace at the end");
        }
        char character = this.text.charAt(this.position);
        if (Character.isDigit(character) || (character == '.')) {
            if (this.previous == Part.NUMBER) throw this.fail("There is no operator between two numbers");
            this.addMissingMultiplication();
            this.readNumber();
        } else if (Character.isLetter(character) || (character == '_')) {
            this.addMissingMultiplication();
            this.readName();
        } else {
            switch (character) {
                case '(', '[', '{' -> {
                    this.addMissingMultiplication();
                    this.waiting.push(Waiting.BRACKET);
                    this.previous = Part.OPENING_BRACKET;
                }
                case ')', ']', '}' -> {
                    this.finishBracketContent();
                    this.waiting.pop();
                    Waiting owner = this.waiting.peek();
                    if ((owner != null) && (owner.operation() != null) && owner.operation().isFunction()) this.addOperation(this.waiting.pop().operation());
                    this.previous = Part.CLOSING_BRACKET;
                }
                case ',' -> {
                    this.finishBracketContent();
                    this.previous = Part.COMMA;
                }
                case '+' -> this.addOperator(this.isSignAllowed() ? MathOperation.PLUS_SIGN : MathOperation.ADD);
                case '-' -> this.addOperator(this.isSignAllowed() ? MathOperation.NEGATE : MathOperation.SUBTRACT);
                case '*' -> this.addOperator(MathOperation.MULTIPLY);
                case '/' -> this.addOperator(MathOperation.DIVIDE);
                case '%' -> this.addOperator(MathOperation.MODULO);
                case '^' -> this.addOperator(MathOperation.POWER);
                default -> throw this.fail("Unknown character");
            }
            this.position++;
        }
    }

    private void readNumber() {
        int end = this.position + 1;
        while ((end < this.text.length()) && this.isNumberCharacter(end)) end++;
        // An E without digits behind it is the constant e instead of an exponent
        if (isExponent(this.text.charAt(end - 1))) end--;
        // Throws an IllegalArgumentException for things like "1.2.3" and "1e2e3"
        this.addValue(this.addNumber(Double.parseDouble(this.text.substring(this.position, end))));
        this.position = end;
        this.previous = Part.NUMBER;
    }

    private boolean isNumberCharacter(int index) {
        char character = this.text.charAt(index);
        return Character.isDigit(character) || (character == '.') || isExponent(character) || (((character == '+') || (character == '-')) && isExponent(this.text.charAt(index - 1)));
    }

    private static boolean isExponent(char character) {
        return (character == 'e') || (character == 'E');
    }

    /**
     * Takes the longest name that starts here, so {@code log28} is {@code log2} and 8, and {@code pie} is {@code pi} and {@code e}.
     */
    private void readName() {
        int end = this.position;
        while ((end < this.text.length()) && ((end - this.position) < this.maxNameLength) && isNameCharacter(this.text.charAt(end))) end++;
        for (; end > this.position; end--) {
            String name = this.text.substring(this.position, end);
            MathOperation function = MathOperation.getFunction(name);
            if (function != null) {
                this.waiting.push(Waiting.of(function));
                this.previous = Part.FUNCTION;
            } else {
                Integer variable = this.variables.get(name);
                Double constant = CONSTANTS.get(name);
                if ((variable == null) && (constant == null)) continue;
                this.addValue((variable != null) ? variable : this.addNumber(constant));
                this.previous = Part.NAMED_VALUE;
            }
            this.position = end;
            return;
        }
        throw this.fail("Unknown name");
    }

    private static boolean isNameCharacter(char character) {
        return Character.isLetterOrDigit(character) || (character == '_') || (character == '.');
    }

    private static boolean isValidName(@NotNull String name) {
        if (name.isEmpty() || !(Character.isLetter(name.charAt(0)) || (name.charAt(0) == '_'))) return false;
        for (int i = 0; i < name.length(); i++) {
            if (!isNameCharacter(name.charAt(i))) return false;
        }
        return true;
    }

    // ---------------------------------------- Order of the Steps ----------------------------------------

    private void addMissingMultiplication() {
        if ((this.previous == Part.NUMBER) || (this.previous == Part.NAMED_VALUE) || (this.previous == Part.CLOSING_BRACKET)) this.addOperator(MathOperation.MULTIPLY);
    }

    private boolean isSignAllowed() {
        return (this.previous == Part.START) || (this.previous == Part.OPERATOR) || (this.previous == Part.OPENING_BRACKET) || (this.previous == Part.COMMA);
    }

    private void addOperator(@NotNull MathOperation operator) {
        Waiting last = this.waiting.peek();
        while ((last != null) && (last.operation() != null) && last.operation().comesBefore(operator)) {
            this.addOperation(this.waiting.pop().operation());
            last = this.waiting.peek();
        }
        this.waiting.push(Waiting.of(operator));
        this.previous = Part.OPERATOR;
    }

    /**
     * Everything since the last opening bracket is complete now.
     */
    private void finishBracketContent() {
        while (true) {
            Waiting last = this.waiting.peek();
            if (last == null) throw this.fail("There is no opening bracket for this");
            if (last.operation() == null) return;
            this.addOperation(this.waiting.pop().operation());
        }
    }

    // ---------------------------------------- Steps ----------------------------------------

    private void addOperation(@NotNull MathOperation operation) {
        if (this.stackSize < operation.operands) throw this.fail("There are too few values for " + operation);
        this.stackSize -= operation.operands - 1;
        this.addStep(operation.ordinal());
    }

    /**
     * @param index The index of a variable, or the one that {@link #addNumber(double)} returned.
     */
    private void addValue(int index) {
        this.stackSize++;
        this.maxStackSize = Math.max(this.maxStackSize, this.stackSize);
        this.addStep(~index);
    }

    private int addNumber(double number) {
        if (this.numberCount == this.numbers.length) this.numbers = Arrays.copyOf(this.numbers, this.numberCount * 2);
        this.numbers[this.numberCount] = number;
        return this.variables.size() + this.numberCount++;
    }

    private void addStep(int step) {
        if (this.stepCount == this.steps.length) this.steps = Arrays.copyOf(this.steps, this.stepCount * 2);
        this.steps[this.stepCount++] = step;
    }

    @NotNull
    private IllegalArgumentException fail(@NotNull String reason) {
        return new IllegalArgumentException(reason + " (at character " + (this.position + 1) + ")");
    }

    /**
     * What was read last, which decides what the next character means.
     */
    private enum Part {

        START,
        NUMBER,
        /** A variable or constant. */
        NAMED_VALUE,
        FUNCTION,
        /** Includes signs. */
        OPERATOR,
        OPENING_BRACKET,
        CLOSING_BRACKET,
        COMMA

    }

    /**
     * @param operation NULL for an opening bracket.
     */
    private record Waiting(@Nullable MathOperation operation) {

        private static final Waiting BRACKET = new Waiting(null);
        private static final Waiting[] OPERATIONS = Arrays.stream(MathOperation.values()).map(Waiting::new).toArray(Waiting[]::new);

        @NotNull
        private static Waiting of(@NotNull MathOperation operation) {
            return OPERATIONS[operation.ordinal()];
        }

    }

}
