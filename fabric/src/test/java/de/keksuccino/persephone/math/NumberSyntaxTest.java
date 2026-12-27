package de.keksuccino.persephone.math;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigInteger;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The checks have to accept exactly the same text as Java, so Java's own parsers decide what is right here.
 */
class NumberSyntaxTest {

    private static final String CHARACTERS = "00123456789..+-eEfFdDxXpPNaInity_, \t\u00A0\u0663";

    private final RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(42L);

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "+", "-", ".", "+.", "5", "+5", "-5", "--5", "- 5", " 5 ", "\t5\n", "5.", ".5", "-.5", "5.5.5", "1e", "1e+", "1e5", "1E-5", ".e5", "1e5.5", "1e99999999999", "5d", "5F", "5dd", "d", "1e5f",
            "NaN", "-NaN", "nan", "NaNd", "Infinity", "-Infinity", "Infinityf", "Inf", "0x", "0x1", "0x1p3", "-0X.8P-2d", "0x1p", "0x1.p1", "1_000", "1,5", "\u0663", "5\u00A0", "\uD83D\uDE00", "00000000000000000000000000000005",
            "2147483647", "2147483648", "-2147483648", "-2147483649", "9223372036854775807", "9223372036854775808", "-9223372036854775808", "-9223372036854775809"})
    void acceptsTheSameTextAsJava(String text) {
        assertSameAsJava(text);
    }

    @Test
    void acceptsTheSameRandomTextAsJava() {
        for (int i = 0; i < 40_000; i++) {
            StringBuilder text = new StringBuilder();
            for (int length = this.random.nextInt(1, 7); length > 0; length--) text.append(this.randomCharacter());
            assertSameAsJava(text.toString());
        }
    }

    @Test
    void acceptsTheSameDamagedNumbersAsJava() {
        for (int i = 0; i < 20_000; i++) {
            StringBuilder text = new StringBuilder(this.random.nextBoolean() ? Double.toString(Double.longBitsToDouble(this.random.nextLong())) : Long.toString(this.random.nextLong() >> this.random.nextInt(64)));
            assertSameAsJava(text.toString());
            text.setCharAt(this.random.nextInt(text.length()), this.randomCharacter());
            assertSameAsJava(text.toString());
        }
    }

    @Test
    void findsTheExactLimitsOfWholeNumbers() {
        for (long limit : new long[]{Integer.MIN_VALUE, Integer.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE}) {
            for (int offset = -25; offset <= 25; offset++) assertSameAsJava(BigInteger.valueOf(limit).add(BigInteger.valueOf(offset)).toString());
        }
    }

    private char randomCharacter() {
        return CHARACTERS.charAt(this.random.nextInt(CHARACTERS.length()));
    }

    private static void assertSameAsJava(String text) {
        assertEquals(isParsable(Integer::parseInt, text), MathUtils.isInteger(text), text);
        assertEquals(isParsable(Long::parseLong, text), MathUtils.isLong(text), text);
        assertEquals(isParsable(Double::parseDouble, text), MathUtils.isDouble(text), text);
        assertEquals(isParsable(Float::parseFloat, text), MathUtils.isFloat(text), text);
    }

    private static boolean isParsable(Consumer<String> parser, String text) {
        try {
            parser.accept(text);
            return true;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

}
