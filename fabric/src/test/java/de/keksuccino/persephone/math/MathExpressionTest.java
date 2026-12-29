package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that expressions give the results people know from calculators, math books and programming languages.
 */
class MathExpressionTest {

    private static final Pattern LAST_NUMBER = Pattern.compile("(\\d+)\\D*$");

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2 + 1 - 10|-7.0", "10 - 4 - 3|3.0", "100 / 10 / 5|2.0", "2 * 3 % 4|2.0", "7 % -3|1.0", "-7 % 3|-1.0", "5000000*2|1.0E7", "0.1 + 0.2|0.30000000000000004", "1/3|0.3333333333333333",
            "-2^2|-4.0", "(-2)^2|4.0", "2^-1|0.5", "2^3^2|512.0", "2^-1^2|0.5", "2^-1*3|1.5", "2 * -3^2|-18.0", "--1|1.0", "2--1|3.0", "2 + -3|-1.0", "2 * + 3|6.0", "+5|5.0", "+-+5|-5.0",
            "[2 + {3 * (1 + 1)}]|8.0", "((2))|2.0"
    })
    void operatorsAndBrackets(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @ValueSource(strings = {"  7  ", "\t7\n", "\u20037\u2003", "( 1 + 6 )", "abs ( -7 )", "abs\n- 7", "pow ( 7 , 1 )", "3 + 2 ^ 2", "3\n+\n4"})
    void whitespaceIsAllowedBetweenAllParts(String expression) {
        assertEquals("7.0", calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2pi|2*3.141592653589793", "2(3 + 1)|2*4", "(2)(3)|2*3", "(2)3|2*3", "pi 2|3.141592653589793*2", "pi e|3.141592653589793*2.718281828459045", "2 sin(1)|2*sin(1)", "2sin(1)cos(1)|2*sin(1)*cos(1)",
            "sin(1)2|sin(1)*2", "2^3(4)|2^3*4", "1/2pi|1/2*pi", "6/2(1+2)|6/2*(1+2)", "7%2(3)|7%2*3", "-2pi|(-2)*pi"
    })
    void multiplicationsWithoutSignAreNormalOnes(String expression, String sameExpression) {
        assertEquals(calculate(sameExpression), calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            ".5 + 5.|5.5", "2e3|2000.0", "2E3|2000.0", "2e-1|0.2", "2e+1|20.0", "2e|5.43656365691809", "2e - 1|4.43656365691809", "2e+pi|8.578156310507882", "2e 3|16.30969097075427", "1e2e|271.8281828459045",
            "2exp(0)|2.0", "e|2.718281828459045", "pi|3.141592653589793", "π|3.141592653589793", "φ|1.618033988749895", "1e999|Infinity", "1e999 - 1e999|NaN", "sqrt(-1)|NaN"
    })
    void numbersAndConstants(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "sin(0)|0.0", "cos(0)|1.0", "tan(0)|0.0", "asin(0)|0.0", "acos(1)|0.0", "atan(0)|0.0", "sinh(0)|0.0", "cosh(0)|1.0", "tanh(0)|0.0", "abs(-3.5)|3.5", "ceil(1.2)|2.0", "floor(-1.2)|-2.0",
            "sqrt(16)|4.0", "cbrt(27)|3.0", "exp(0)|1.0", "expm1(0)|0.0", "log(e)|1.0", "log10(1000)|3.0", "log1p(0)|0.0", "pow(2, 10)|1024.0", "pow[2, {3}]|8.0", "pow(pow(2, 1 + 1), 3)|64.0",
            "signum(-3)|-1.0", "signum(0)|0.0", "signum(sqrt(-1))|NaN"
    })
    void functions(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @Test
    void cotangentIsCalculatedFromTheTangent() {
        assertEquals(1.0D / Math.tan(1.0D), MathExpression.parse("cot(1)").evaluate());
    }

    @Test
    void logarithmsOfPowersOfTwoAreExact() {
        MathExpression log2 = MathExpression.parse("log2(x)", "x");
        for (int exponent = Double.MIN_EXPONENT - 52; exponent <= Double.MAX_EXPONENT; exponent++) assertEquals(exponent, log2.evaluate(Math.scalb(1.0D, exponent)));
        for (double number : new double[]{3.0D, 0.1D, 1.0E300D, Math.nextUp(8.0D), Math.nextDown(8.0D)}) assertEquals(Math.log(number) / Math.log(2.0D), log2.evaluate(number));
        assertEquals(Double.NEGATIVE_INFINITY, log2.evaluate(0.0D));
        assertEquals(Double.POSITIVE_INFINITY, log2.evaluate(Double.POSITIVE_INFINITY));
        assertEquals(Double.NaN, log2.evaluate(-8.0D));
        assertEquals(Double.NaN, log2.evaluate(Double.NaN));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // The next value, with its powers and all multiplications without a sign
            "sin 1 + 2|sin(1) + 2", "sin 2 * 3|sin(2) * 3", "sin 2 % 3|sin(2) % 3", "sqrt 4 / 2|1", "sin 2pi|sin(2*pi)", "sin 2^2|sin(4)", "sin 2^3^2|sin(2^9)", "sin 2^3 pi|sin(8*pi)", "sin 2(3)|sin(6)", "sin 2 pi e + 1|sin(2*pi*e) + 1",
            // Signs
            "sin -1|sin(-1)", "sin --1|sin(1)", "sin +1|sin(1)", "sin - 1 - 1|sin(-1) - 1", "sin -2^2|sin(-4)", "sin -2pi|sin(-2*pi)", "sin -(1)(2)|sin(-2)", "-sin 1|0 - sin(1)", "2 - sin 1|2 - sin(1)",
            // More than one function
            "sin cos 1|sin(cos(1))", "sin cos 1 + 1|sin(cos(1)) + 1", "sin cos 2pi|sin(cos(2*pi))", "sin -cos 1|sin(-cos(1))", "sin cos(1)(2)|sin(cos(1)*2)", "sin 1 cos 2|sin(1) * cos(2)", "2sin 2pi cos 3pi|2 * sin(2*pi) * cos(3*pi)",
            "sin cos 1 cos 2|sin(cos(1)) * cos(2)", "sin 1 + cos 1|sin(1) + cos(1)", "sin 2pow(2, 3)|sin(2) * 8",
            // As a part of something bigger
            "3 * sqrt 16 + 4|16", "2^sin 1|2^sin(1)", "2^sin 1 + 1|2^sin(1) + 1", "2^sin 2pi|2^sin(2*pi)", "2^sin 2^2|2^sin(4)", "(sin 1) 2|sin(1) * 2", "pow(sin 1, cos 1 + 1)|pow(sin(1), cos(1) + 1)", "sin(cos 1 + 1)|sin(cos(1) + 1)", "log2 8|3",
            // With brackets, only these belong to the function
            "sin(1)^2|(sin(1))^2", "sin (1)^2|(sin(1))^2", "sin(1)(2)|(sin(1)) * 2", "sin(1)pi|(sin(1)) * pi", "sin(1) + 2|2 + sin(1)", "2^sin(1)^2|2^((sin(1))^2)"
    })
    void functionsWithoutBracketsTakeTheNextValue(String expression, String sameExpression) {
        assertEquals(calculate(sameExpression), calculate(expression));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0", "0 * -1", "0 / -5", "-5 % 5", "abs(0) * -3", "ceil(-0.5)", "signum(-0)", "sin(-0)", "sqrt(-0)", "-0 - 0", "-(1 - 1)"})
    void zeroNeverHasASign(String expression) {
        assertEquals("0.0", calculate(expression));
        assertEquals("0.0", Double.toString(MathExpression.parse(expression + " + x * -1", "x").evaluate(0.0D)));
        assertEquals("0.0", Double.toString(MathExpression.parse("x", "x").evaluate(-0.0D)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Missing values and operators
            "", "   ", "2 3", "2 .5", "*3", "3*", "2 */ 3", "2 ** 3", "2 // 3", "-", "+", "2 + + ", "sin", "sin -", "sin * 2", "sin^2(1)", "sin 1 2",
            // Numbers
            "1.2.3", "1e2.5", ".", "..5", "1 + .", "1,5 + 1", "1 000", "0x10", "5d", "٣", "2٣",
            // Names are whole words
            "log28", "pie", "pi2", "pipi", "e2", "2ee", "1e2e3", "sinpi", "sin1", "sinh1", "ππ", "x", "E", "PI", "Sin(1)", "max(1, 2)", "NaN", "Infinity",
            // Brackets
            "(1", "1)", "((2)", "(2))", "(2]", "[2)", "{2)", "([2)]", "sin(1]", "()", "2()", "(", ")", "sin(", "( + )",
            // The number of values
            "sin()", "sin(1, 2)", "pow()", "pow(2)", "pow(1, 2, 3)", "pow(1, 2, )", "pow(1, )", "pow(, 1)", "pow(1 2)", "pow 2", "pow 2, 3", "pow((1, 2))", "pow((1, 2), 3)", "pow(sin(1, 2))", "sin(pow(1), 2)", "1, 2", "(1, 2)", "2 (3, 4)", "sin 1, 2", ",",
            "(2, 3) +", "2 3 +",
            // Unknown characters
            "1 \u00a0+ 1", "2 ! 3", "2 & 3", "1 = 1", "50€"
    })
    void rejectsInvalidExpressions(String expression) {
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1 + log28|5", "'  pie'|3", "2 3|3", "1.2.3|4", "2 ** 3|4", "(1 + ]|6", "(2]|3", "1 + 2)|6", "2 * (3 + (4)|5", "2 + ()|6", "sin()|5", "sin(1, 2)|6", "pow(1)|6", "pow(1, 2, 3)|9", "1 + pow 2, 3|5",
            "(1, 2)|3", "1 + $|5", "1 *|4"
    })
    void errorsKnowTheirPosition(String expression, int character) {
        String message = assertThrows(IllegalArgumentException.class, () -> MathExpression.parse(expression)).getMessage();
        Matcher matcher = LAST_NUMBER.matcher(message);
        assertTrue(matcher.find(), message);
        assertEquals(character, Integer.parseInt(matcher.group(1)), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/0", "1/-0", "5 % 0", "cot(0)", "cot 0", "2 * (1/0)"})
    void dividingByZeroFailsEveryTime(String expression) {
        MathExpression parsed = MathExpression.parse(expression);
        assertThrows(ArithmeticException.class, parsed::evaluate);
        assertThrows(ArithmeticException.class, parsed::evaluate);
    }

    @Test
    void variablesKeepTheirOrder() {
        MathExpression expression = MathExpression.parse("2width - height^2 + pi - x_1.a", "width", "height", "x_1.a");
        assertEquals(20.0D - 9.0D + Math.PI - 0.5D, expression.evaluate(10.0D, 3.0D, 0.5D));
        assertEquals(Math.PI, expression.evaluate(0.0D, 0.0D, 0.0D));
        assertThrows(IllegalArgumentException.class, expression::evaluate);
        assertThrows(IllegalArgumentException.class, () -> expression.evaluate(1.0D, 2.0D));
    }

    @Test
    void variablesAreWholeWords() {
        assertEquals(7.0D, MathExpression.parse("coins_record", "coins", "coins_record").evaluate(1.0D, 7.0D));
        assertEquals(6.0D, MathExpression.parse("a b", "a", "b").evaluate(2.0D, 3.0D));
        assertEquals(Math.sin(6.0D), MathExpression.parse("sin a b", "a", "b").evaluate(2.0D, 3.0D));
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("ab", "a", "b"));
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("a2", "a"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sin", "pi", "e", "1a", ".a", "a b", "a-b"})
    void rejectsInvalidVariableNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("1", name));
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("a", "a", "a"));
    }

    @Test
    void hugeExpressionsNeitherOverflowNorFreeze() {
        int size = 100_000;
        assertTimeoutPreemptively(Duration.ofSeconds(20L), () -> {
            assertEquals("1.0", calculate("(".repeat(size) + "1" + ")".repeat(size)));
            assertEquals("1.0", calculate("-".repeat(size) + "1"));
            assertEquals("1.0", calculate("abs(".repeat(size) + "1" + ")".repeat(size)));
            assertEquals("1.0", calculate("abs ".repeat(size) + "1"));
            assertEquals("1.0", calculate("abs 1 ".repeat(size)));
            assertEquals("1.0", calculate("1^".repeat(size) + "1"));
            assertEquals("100001.0", calculate("1" + "+1".repeat(size)));
            assertEquals("Infinity", calculate("e ".repeat(size)));
            assertEquals("Infinity", calculate("abs " + "e ".repeat(size)));
            assertEquals("Infinity", calculate("9".repeat(size)));
            assertEquals("1.0", calculate(" ".repeat(size) + "1" + " ".repeat(size)));
            assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("(".repeat(size)));
            assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("x".repeat(size)));
        });
    }

    /**
     * Compares random expressions with a second calculator that works in a completely different way. About a third of them has a random mistake.
     */
    @Test
    void randomExpressionsFollowTheRules() {
        Random random = new Random(42L);
        int results = 0;
        int errors = 0;
        for (int i = 0; i < 30_000; i++) {
            List<String> parts = new ArrayList<>();
            addRandomExpression(random, parts, 4);
            if (random.nextInt(3) == 0) addMistake(random, parts);
            String expression = join(random, parts);
            Object expected = calculateOrFail(() -> RecursiveCalculator.calculate(parts));
            assertEquals(expected, calculateOrFail(() -> MathExpression.parse(expression).evaluate()), expression);
            if (expected instanceof Double) {
                results++;
            } else {
                errors++;
            }
        }
        assertTrue((results > 10_000) && (errors > 5_000), results + " results, " + errors + " errors");
    }

    private static void addRandomExpression(@NotNull Random random, @NotNull List<String> parts, int depth) {
        switch (random.nextInt((depth > 0) ? 11 : 3)) {
            case 0, 1 -> parts.add(pick(random, "0", "1", "2", "3", "7.25", ".5", "4.", "2e3", "1.5E-2"));
            case 2 -> parts.add(pick(random, "pi", "e"));
            case 3, 4, 5 -> {
                addRandomExpression(random, parts, depth - 1);
                parts.add(pick(random, "+", "-", "*", "/", "%", "^"));
                addRandomExpression(random, parts, depth - 1);
            }
            case 6 -> {
                parts.add(pick(random, "-", "+"));
                addRandomExpression(random, parts, depth - 1);
            }
            case 7 -> {
                // Next to each other
                addRandomExpression(random, parts, depth - 1);
                addRandomExpression(random, parts, depth - 1);
            }
            case 8 -> {
                parts.add(pick(random, RecursiveCalculator.FUNCTIONS.keySet().stream().sorted().toArray(String[]::new)));
                addRandomExpression(random, parts, depth - 1);
            }
            case 9 -> {
                boolean power = random.nextInt(4) == 0;
                String bracket = pick(random, "()", "[]", "{}");
                if (power) {
                    parts.add("pow");
                } else if (random.nextBoolean()) {
                    parts.add(pick(random, RecursiveCalculator.FUNCTIONS.keySet().stream().sorted().toArray(String[]::new)));
                }
                parts.add(bracket.substring(0, 1));
                addRandomExpression(random, parts, depth - 1);
                if (power) {
                    parts.add(",");
                    addRandomExpression(random, parts, depth - 1);
                }
                parts.add(bracket.substring(1));
            }
            default -> {
                parts.add("(");
                addRandomExpression(random, parts, depth - 1);
                parts.add(")");
            }
        }
    }

    private static void addMistake(@NotNull Random random, @NotNull List<String> parts) {
        int index = random.nextInt(parts.size());
        switch (random.nextInt(3)) {
            case 0 -> parts.remove(index);
            case 1 -> parts.set(index, pick(random, "(", ")", "]", ",", "*", "-", "sin", "pow", "2", "e"));
            default -> parts.add(index, pick(random, "(", ")", "]", ",", "*", "-", "sin", "pow", "2", "e"));
        }
    }

    /**
     * Adds random whitespace, and always where two parts would turn into a different one without it.
     */
    @NotNull
    private static String join(@NotNull Random random, @NotNull List<String> parts) {
        StringBuilder expression = new StringBuilder();
        String last = "";
        for (String part : parts) {
            boolean lastIsWord = !last.isEmpty() && Character.isLetter(last.charAt(0));
            boolean isWord = Character.isLetter(part.charAt(0));
            boolean isNumber = RecursiveCalculator.isNumber(part);
            // Numbers can be directly in front of names, except for the ones that start like an exponent
            boolean needsWhitespace = lastIsWord ? (isWord || isNumber) : (RecursiveCalculator.isNumber(last) && (isNumber || part.startsWith("e")));
            expression.append(needsWhitespace ? " " : pick(random, "", "", " ", "\t ")).append(part);
            last = part;
        }
        return expression.append(pick(random, "", " ")).toString();
    }

    @NotNull
    private static String pick(@NotNull Random random, @NotNull String... values) {
        return values[random.nextInt(values.length)];
    }

    /**
     * @return The result, or the class of the exception.
     */
    @NotNull
    private static Object calculateOrFail(@NotNull DoubleSupplier calculation) {
        try {
            return calculation.getAsDouble();
        } catch (IllegalArgumentException | ArithmeticException ex) {
            return ex.getClass();
        }
    }

    private static String calculate(String expression) {
        return Double.toString(MathExpression.parse(expression).evaluate());
    }

}
