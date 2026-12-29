package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the text of a {@link MathExpression} once from left to right and brings its parts into the order of {@link MathExpression#steps}. This is the shunting-yard algorithm: Numbers, constants and
 * variables become steps right away. Operators, functions and opening brackets wait on a stack ({@link #waiting}) until all of their values are there.
 *
 * <p>Every part gets checked as soon as it gets read, so errors always know the exact position, and every waiting operation is sure to have its values when it becomes a step.</p>
 */
final class MathExpressionParser {

    private static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "π", Math.PI, "e", Math.E, "φ", 1.618033988749895D);

    private final String text;
    private final Map<String, Integer> variables = new HashMap<>();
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
        this.text = expression;
        for (String variable : variables) {
            if (!isValidName(variable) || (MathOperation.getFunction(variable) != null) || CONSTANTS.containsKey(variable)) throw new IllegalArgumentException("Not a valid name for a variable: " + variable);
            if (this.variables.putIfAbsent(variable, this.variables.size()) != null) throw new IllegalArgumentException("There are two variables with the same name: " + variable);
        }
    }

    @NotNull
    MathExpression parse() {
        this.skipWhitespace();
        while (this.position < this.text.length()) {
            this.readPart();
            this.skipWhitespace();
        }
        if (this.previous == Part.START) throw this.fail("There is nothing to calculate");
        if (!this.previous.isValue) throw this.fail("There is a value missing at the end");
        while (!this.waiting.isEmpty()) {
            Waiting last = this.waiting.pop();
            if (last.isBracket()) throw fail("This bracket never gets closed", last.bracketPosition());
            this.addOperation(last.operation());
        }
        return new MathExpression(Arrays.copyOf(this.steps, this.stepCount), Arrays.copyOf(this.numbers, this.numberCount), this.variables.size(), this.maxStackSize);
    }

    // ---------------------------------------- Reading ----------------------------------------

    private void skipWhitespace() {
        while ((this.position < this.text.length()) && Character.isWhitespace(this.text.charAt(this.position))) this.position++;
    }

    private void readPart() {
        char character = this.text.charAt(this.position);
        if (((character >= '0') && (character <= '9')) || (character == '.')) {
            this.readNumber();
        } else if (isNameStart(character)) {
            this.readName();
        } else {
            switch (character) {
                case '(', '[', '{' -> {
                    this.addMissingMultiplication(false);
                    this.openBracket(null);
                }
                case ')', ']', '}' -> this.closeBracket(character);
                case ',' -> this.finishValueOfFunction();
                case '+' -> {
                    // As a sign, it does nothing
                    if (this.previous.isValue) this.addOperator(MathOperation.ADD);
                    this.previous = Part.OPERATOR;
                }
                case '-' -> {
                    if (this.previous.isValue) {
                        this.addOperator(MathOperation.SUBTRACT);
                    } else {
                        this.addPrefix(MathOperation.NEGATE);
                    }
                }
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
        if (this.previous == Part.NUMBER) throw this.fail("There is no operator between two numbers");
        // An E without digits behind it isn't part of the number, so 2e3 is 2000, but 2e is 2 times the constant e
        int end = NumberSyntax.findDecimalEnd(this.text, this.position, this.text.length());
        if (end < 0) throw this.fail("This dot has no digits");
        this.addMissingMultiplication(false);
        this.addValue(this.addNumber(Double.parseDouble(this.text.substring(this.position, end))));
        this.position = end;
        this.previous = Part.NUMBER;
    }

    /**
     * Always reads the whole word, so {@code pie} is an unknown name and not {@code pi} and {@code e}. That way, typos never turn into a wrong result.
     */
    private void readName() {
        int end = this.position + 1;
        while ((end < this.text.length()) && isNameCharacter(this.text.charAt(end))) end++;
        String name = this.text.substring(this.position, end);
        MathOperation function = MathOperation.getFunction(name);
        if (function != null) {
            this.readFunction(function, end);
            return;
        }
        Integer variable = this.variables.get(name);
        Double constant = CONSTANTS.get(name);
        if ((variable == null) && (constant == null)) throw this.fail("Unknown name: " + name);
        this.addMissingMultiplication(false);
        this.addValue((variable != null) ? variable : this.addNumber(constant));
        this.position = end;
        this.previous = Part.OTHER_VALUE;
    }

    private void readFunction(@NotNull MathOperation function, int nameEnd) {
        int nameStart = this.position;
        this.addMissingMultiplication(true);
        this.position = nameEnd;
        this.skipWhitespace();
        if ((this.position < this.text.length()) && ("([{".indexOf(this.text.charAt(this.position)) >= 0)) {
            this.openBracket(function);
            this.position++;
        } else {
            if (function.operands > 1) throw fail(function.functionName + " needs brackets around its values", nameStart);
            this.addPrefix(function);
        }
    }

    private static boolean isNameStart(char character) {
        return Character.isLetter(character) || (character == '_');
    }

    private static boolean isNameCharacter(char character) {
        return Character.isLetterOrDigit(character) || (character == '_') || (character == '.');
    }

    private static boolean isValidName(@NotNull String name) {
        if (name.isEmpty() || !isNameStart(name.charAt(0))) return false;
        for (int i = 1; i < name.length(); i++) {
            if (!isNameCharacter(name.charAt(i))) return false;
        }
        return true;
    }

    // ---------------------------------------- Order of the Steps ----------------------------------------

    /**
     * Two values next to each other get multiplied, like in {@code 2pi}. That's a normal multiplication, except for functions without brackets: they also take all values that get multiplied like that,
     * so {@code sin 2pi} is {@code sin(2pi)}. Only the next function starts a new value, so {@code sin 2 cos 3} is {@code sin(2) * cos(3)}, like in math books.
     */
    private void addMissingMultiplication(boolean beforeFunction) {
        if (!this.previous.isValue) return;
        this.addOperationsBefore(MathOperation.MULTIPLY_IN_FUNCTION);
        // Every weaker operator would already have finished the function, so it's the last one that waits if this is still a part of its value
        Waiting last = this.waiting.peek();
        boolean inFunction = !beforeFunction && (last != null) && !last.isBracket() && last.operation().isFunction();
        this.addOperator(inFunction ? MathOperation.MULTIPLY_IN_FUNCTION : MathOperation.MULTIPLY);
    }

    /**
     * For operators between two values.
     */
    private void addOperator(@NotNull MathOperation operator) {
        this.requireValue();
        this.addOperationsBefore(operator);
        this.waiting.push(Waiting.of(operator));
        this.previous = Part.OPERATOR;
    }

    /**
     * For signs and functions without brackets. They belong to the value behind them, so nothing in front of them can be complete yet.
     */
    private void addPrefix(@NotNull MathOperation prefix) {
        this.waiting.push(Waiting.of(prefix));
        this.previous = Part.OPERATOR;
    }

    /**
     * Adds everything that has to get calculated before the next operator.
     */
    private void addOperationsBefore(@NotNull MathOperation next) {
        Waiting last = this.waiting.peek();
        while ((last != null) && !last.isBracket() && last.operation().comesBefore(next)) {
            this.addOperation(this.waiting.pop().operation());
            last = this.waiting.peek();
        }
    }

    /**
     * @param function The function that gets the values in the brackets, or NULL for normal brackets.
     */
    private void openBracket(@Nullable MathOperation function) {
        this.waiting.push(new Waiting(function, this.position, this.stackSize));
        this.previous = Part.OPENING_BRACKET;
    }

    private void closeBracket(char closingBracket) {
        if (this.previous != Part.OPENING_BRACKET) this.finishValue();
        Waiting bracket = this.waiting.poll();
        if (bracket == null) throw this.fail("There is no opening bracket for this");
        if (closingBracket != getClosingBracket(this.text.charAt(bracket.bracketPosition()))) throw this.fail("This isn't the same kind of bracket as the opening one");
        MathOperation function = bracket.operation();
        int values = this.stackSize - bracket.valuesBefore();
        if (function != null) {
            if (values < function.operands) throw this.fail(function.functionName + " has too few values, it needs " + function.operands);
            this.addOperation(function);
        } else if (values == 0) {
            throw this.fail("There is nothing in these brackets");
        }
        this.previous = Part.OTHER_VALUE;
    }

    private static char getClosingBracket(char openingBracket) {
        return switch (openingBracket) {
            case '(' -> ')';
            case '[' -> ']';
            default -> '}';
        };
    }

    private void finishValueOfFunction() {
        this.finishValue();
        Waiting bracket = this.waiting.peek();
        MathOperation function = (bracket != null) ? bracket.operation() : null;
        if (function == null) throw this.fail("Commas only separate the values of functions, and decimal numbers need a dot");
        if ((this.stackSize - bracket.valuesBefore()) == function.operands) throw this.fail(function.functionName + " has too many values, it only needs " + function.operands);
        this.previous = Part.OPERATOR;
    }

    /**
     * Adds everything since the last opening bracket or comma. After that, the last thing that waits is the bracket, or nothing if there is none.
     */
    private void finishValue() {
        this.requireValue();
        while (!this.waiting.isEmpty() && !this.waiting.peek().isBracket()) this.addOperation(this.waiting.pop().operation());
    }

    private void requireValue() {
        if (!this.previous.isValue) throw this.fail("There is a value missing in front of this");
    }

    // ---------------------------------------- Steps ----------------------------------------

    private void addOperation(@NotNull MathOperation operation) {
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
        return fail(reason, this.position);
    }

    @NotNull
    private static IllegalArgumentException fail(@NotNull String reason, int position) {
        return new IllegalArgumentException(reason + " (at character " + (position + 1) + ")");
    }

    /**
     * What was read last, which decides what the next character means.
     */
    private enum Part {

        START(false),
        /** Everything that needs a value behind it: operators, signs, functions without brackets and commas. */
        OPERATOR(false),
        OPENING_BRACKET(false),
        NUMBER(true),
        /** A variable, a constant, or a closing bracket. */
        OTHER_VALUE(true);

        private final boolean isValue;

        Part(boolean isValue) {
            this.isValue = isValue;
        }

    }

    /**
     * @param operation For brackets, this is the function they belong to, or NULL if there is none.
     * @param bracketPosition The index of the opening bracket, or -1 for operators, signs and functions without brackets.
     * @param valuesBefore The size of the stack in front of the bracket. All values after that are in it.
     */
    private record Waiting(@Nullable MathOperation operation, int bracketPosition, int valuesBefore) {

        private static final Waiting[] OPERATIONS = Arrays.stream(MathOperation.values()).map(operation -> new Waiting(operation, -1, 0)).toArray(Waiting[]::new);

        @NotNull
        private static Waiting of(@NotNull MathOperation operation) {
            return OPERATIONS[operation.ordinal()];
        }

        private boolean isBracket() {
            return this.bracketPosition >= 0;
        }

    }

}
