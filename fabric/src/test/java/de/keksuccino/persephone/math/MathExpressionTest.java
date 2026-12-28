package de.keksuccino.persephone.math;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Texts of users depend on all of these results, also on the strange ones, so they must never change.
 */
class MathExpressionTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2 + 1 - 10|-7.0", "10 - 4 - 3|3.0", "100 / 10 / 5|2.0", "2 * 3 % 4|2.0", "7 % -3|1.0", "-7 % 3|-1.0", "5000000*2|1.0E7", "0.1 + 0.2|0.30000000000000004", "1/3|0.3333333333333333",
            "-2^2|-4.0", "(-2)^2|4.0", "2^-1|0.5", "2^3^2|512.0", "2^-1*3|1.5", "2 * -3^2|-18.0", "--1|1.0", "2--1|3.0", "2 + -3|-1.0", "+5|5.0", "-0|-0.0",
            "[2 + {3 * (1 + 1)}]|8.0", "(2]|2.0", "((2))|2.0", "'  7  '|7.0", "'1 +\t2'|3.0"
    })
    void operatorsAndBrackets(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2pi|6.283185307179586", "2(3)|6.0", "(2)(3)|6.0", "2 sin(0)|0.0", "pi2|6.283185307179586", "pipi|9.869604401089358", "e2|5.43656365691809", "2^3(4)|32.0", "π|3.141592653589793", "φ|1.61803398874"
    })
    void multiplicationSignIsOptional(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            ".5 + 5.|5.5", "2e3|2000.0", "2E3|2000.0", "2e-1|0.2", "2e|5.43656365691809", "2e - 1|4.43656365691809", "1e999|Infinity", "1e999 - 1e999|NaN", "sqrt(-1)|NaN"
    })
    void numbers(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "sin(0)|0.0", "cos(0)|1.0", "tan(0)|0.0", "asin(0)|0.0", "acos(1)|0.0", "atan(0)|0.0", "sinh(0)|0.0", "cosh(0)|1.0", "tanh(0)|0.0", "abs(-3.5)|3.5", "ceil(1.2)|2.0", "floor(-1.2)|-2.0",
            "sqrt(16)|4.0", "cbrt(27)|3.0", "exp(0)|1.0", "expm1(0)|0.0", "log(e)|1.0", "log2(8)|3.0", "log10(1000)|3.0", "log1p(0)|0.0", "pow(2, 10)|1024.0",
            "signum(-3)|-1.0", "signum(0)|0.0", "signum(-0)|0.0", "signum(sqrt(-1))|0.0"
    })
    void functions(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "sqrt 16|4.0", "sqrt 8 * 2|4.0", "3 * sqrt 12 + 4|12.0", "(sqrt 16) + 1|5.0", "log28|3.0", "cos(0) + 1|2.0", "pow((2, 10))|1024.0", "(2, 3) +|5.0"
    })
    void functionsWithoutBracketsTakeEverythingBehindThem(String expression, String expected) {
        assertEquals(expected, calculate(expression));
    }

    @Test
    void cotangentIsCalculatedFromTheTangent() {
        assertEquals(1.0D / Math.tan(1.0D), MathExpression.parse("cot(1)").evaluate());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "   ", "2 3", "1.2.3", "1e2e3", "2e+", "2ee", ".", "*3", "3*", "2 */ 3", "2 ** 3", "2 // 3", "sin", "sin -1", "sin()", "()", "2()", "pow(2)", "pow 2, 3", "pow(1, 2, 3)", "1, 2", "(1, 2)",
            "(1", "1)", "((2)", "max(1, 2)", "x", "E", "1 \u00a0+ 1", "1\u2003", "2 ! 3", "2 & 3", "1 = 1", "1,5 + 1", "NaN", "0x10", "5d", "٣"
    })
    void rejectsInvalidExpressions(String expression) {
        assertThrows(IllegalArgumentException.class, () -> MathExpression.parse(expression));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/0", "1/-0", "5 % 0", "cot(0)", "2 * (1/0)"})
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
    void longestNameWins() {
        assertEquals(7.0D, MathExpression.parse("coins_record", "coins", "coins_record").evaluate(1.0D, 7.0D));
        assertEquals(6.0D, MathExpression.parse("ab", "a", "b").evaluate(2.0D, 3.0D));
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
            assertEquals("100001.0", calculate("1" + "+1".repeat(size)));
            assertEquals("Infinity", calculate("e".repeat(size)));
            assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("(".repeat(size)));
            assertThrows(IllegalArgumentException.class, () -> MathExpression.parse("x".repeat(size)));
        });
    }

    private static String calculate(String expression) {
        return Double.toString(MathExpression.parse(expression).evaluate());
    }

}
