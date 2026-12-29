package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderProblem;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholders;
import de.keksuccino.persephone.placeholder.placeholders.Placeholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class NumberPlaceholderTest {

    private static String replace(Placeholder placeholder, String number) {
        return placeholder.getReplacementFor(DeserializedPlaceholderString.of(placeholder.getIdentifier(), placeholder.getParameters().getFirst().getName(), number));
    }

    @ParameterizedTest
    @CsvSource({"3.14,4,3", "-3.14,-3,-4", "42.0,42,42", "-0.0,0,0", "-0.5,0,-1", "4.9E-324,1,0", "0x1.0p63,9223372036854775808,9223372036854775808", "' 3.14 ',4,3", "NaN,NaN,NaN", "-Infinity,-Infinity,-Infinity"})
    void ceilAndFloorReturnWholeNumbers(String number, String ceil, String floor) {
        assertEquals(ceil, replace(Placeholders.MATH_CEIL, number));
        assertEquals(floor, replace(Placeholders.MATH_FLOOR, number));
    }

    @ParameterizedTest
    @CsvSource({"-5,5,-5", "5,5,-5", "+5,+5,-5", "0,0,0", "-0,-0,-0", "-1234567890123456789,1234567890123456789,-1234567890123456789", "-9223372036854775808,9223372036854775808,-9223372036854775808", "9223372036854775807,9223372036854775807,-9223372036854775807",
            "-5.0,5.0,-5.0", "2.50,2.50,-2.5", "-1e3,1000.0,-1e3", "NaN,NaN,NaN"})
    void absoluteAndNegativeNumbersKeepAllDigits(String number, String absolute, String negative) {
        assertEquals(absolute, replace(Placeholders.ABSOLUTE_NUMBER, number));
        assertEquals(negative, replace(Placeholders.NEGATE_NUMBER, number));
    }

    @ParameterizedTest
    @CsvSource({"3.5,1", "-3.5,-1", "0,0", "-0.0,0", "NaN,0"})
    void sign(String number, String expected) {
        assertEquals(expected, replace(Placeholders.MATH_SIGN, number));
    }

    @Test
    void calculatedNumbersAlwaysHaveADecimalPoint() {
        assertEquals("0.0", replace(Placeholders.MATH_SIN, "0"));
        assertEquals("1.0", replace(Placeholders.MATH_COS, "0"));
        assertEquals("1.0", replace(Placeholders.MATH_COSH, "0"));
        assertEquals("NaN", replace(Placeholders.MATH_TAN, "NaN"));
    }

    @Test
    void invalidNumbersKeepThePlaceholder() {
        for (Placeholder placeholder : new Placeholder[]{Placeholders.MATH_CEIL, Placeholders.MATH_SIN, Placeholders.MATH_SIGN, Placeholders.ABSOLUTE_NUMBER, Placeholders.NEGATE_NUMBER}) {
            assertNull(replace(placeholder, ""));
            assertNull(replace(placeholder, "1,5"));
            assertNull(placeholder.getReplacementFor(DeserializedPlaceholderString.of(placeholder.getIdentifier())));
        }
    }

    @ParameterizedTest
    @CsvSource({"10,15,15,10", "1.50,1.5,1.50,1.50", "-1,-2,-1,-2", "1e3,999,1e3,999"})
    void comparingKeepsTheNumbersAsTheyAre(String first, String second, String max, String min) {
        assertEquals(max, Placeholders.MAX_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("max_num", "first", first, "second", second)));
        assertEquals(min, Placeholders.MIN_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("min_num", "first", first, "second", second)));
        assertNull(Placeholders.MAX_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("max_num", "first", first)));
    }

    /**
     * Their parameters accept these numbers too, so nothing would tell the user why the placeholder doesn't work.
     */
    @Test
    void whitespaceInNumbersNeverMatters() {
        assertEquals("1000", replace(Placeholders.ABSOLUTE_NUMBER, "- 1\t000"));
        assertEquals("1001", replace(Placeholders.MATH_CEIL, "1 000.5"));
        assertEquals("1000", Placeholders.MAX_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("max_num", "first", "1 000", "second", "999")));
        assertEquals("1000.26", Placeholders.MATH_ROUND.getReplacementFor(DeserializedPlaceholderString.of("math_round", "num", "1 000.256", "decimals", "2")));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"3.14159,2,3.14", "3.14159,0,3", "3.14159,-1,3", "3.14159,null,3", "3.14159,abc,3", "3.14159,2.0,3", "2.5,0,3", "-2.5,0,-2", "2.50,2,2.5", "1.005,2,1.01", "5,3,5", "0.001,2,0", "-0.001,2,0", "' 1.25 ',' 1 ',1.3",
            "123456789012345678901234.56,1,123456789012345678901234.6", "NaN,0,0", "NaN,2,null", "5d,2,null", "abc,2,null", "null,2,null"})
    void rounding(String number, String decimals, String expected) {
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("math_round");
        if (number != null) dps.params.put("num", number);
        if (decimals != null) dps.params.put("decimals", decimals);
        assertEquals(expected, Placeholders.MATH_ROUND.getReplacementFor(dps));
    }

    /**
     * Without limits, these numbers would freeze the game and fill the memory.
     */
    @Test
    void roundingSurvivesExtremeNumbers() {
        assertNull(Placeholders.MATH_ROUND.getReplacementFor(DeserializedPlaceholderString.of("math_round", "num", "1e999999999", "decimals", "2")));
        assertEquals("0", Placeholders.MATH_ROUND.getReplacementFor(DeserializedPlaceholderString.of("math_round", "num", "1e-999999999", "decimals", "2")));
        assertEquals("0", Placeholders.MATH_ROUND.getReplacementFor(DeserializedPlaceholderString.of("math_round", "num", "0e999999999", "decimals", "2")));
        assertEquals("1.5", Placeholders.MATH_ROUND.getReplacementFor(DeserializedPlaceholderString.of("math_round", "num", "1.5", "decimals", "2147483647")));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"67,10,2,1000011", "ff,16,10,255", "255,10,16,FF", "-255,10,16,-FF", "+7,10,8,7", "0.1,2,10,0.5", "0.1,10,2,0.0001100110011001", ".5,10,2,0.1", "5.,10,10,5", "-0,10,2,0", "zz,36,10,1295",
            "340282366920938463463374607431768211455,10,16,FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF", "12,99,abc,12", "12,null,null,12", "12,2,10,null", "1.2.3,10,2,null", "--5,10,2,null", "'',10,2,null", "null,10,2,null"})
    void baseConversion(String input, String from, String to, String expected) {
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("number_base_convert");
        if (input != null) dps.params.put("input", input);
        if (from != null) dps.params.put("from_base", from);
        if (to != null) dps.params.put("to_base", to);
        // Twice, because the second one comes from the cache
        assertEquals(expected, Placeholders.NUMBER_BASE_CONVERT.getReplacementFor(dps));
        assertEquals(expected, Placeholders.NUMBER_BASE_CONVERT.getReplacementFor(dps));
    }

    /**
     * New placeholders start with base 2, but a missing one counts as 10, so the user has to know that it's missing.
     */
    @Test
    void missingTargetBasesAreAProblem() {
        BuiltInPlaceholders.register();
        List<PlaceholderProblem> problems = PlaceholderParser.findProblems(DeserializedPlaceholderString.of("number_base_convert", "input", "67").toString());
        assertEquals(1, problems.size());
        assertEquals(PlaceholderProblem.Type.MISSING_PARAMETER, problems.getFirst().type());
        assertEquals("to_base", problems.getFirst().parameterName());
        assertEquals("2", Placeholders.NUMBER_BASE_CONVERT.getDefaultPlaceholderString().params.get("to_base"));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"2 + 1 - 10,true,-7.0", "2 + 1 - 10,FALSE,-7", "5000000*2,null,10000000", "5000000*-2,true,-10000000", "12345678.5,true,12345678.5", "9999999,true,9999999.0", "0.001,true,0.001", "0.00012,true,0.00012", "2^60,true,1152921504606846976", "1e23,true,100000000000000000000000", "0*-1,true,0.0", "0*-1,false,0", "-0.4,false,0", "1e999,true,Infinity", "5000000*2,false,10000000", "5/2,abc,2.5", "5/2,false,3", "sqrt(-1),true,NaN", "sqrt(-1),false,0", "1e999,false,9223372036854775807", "1/0,true,null", "2 +,false,null", "'',true,null", "null,true,null"})
    void calculator(String expression, String decimal, String expected) {
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("calc");
        if (expression != null) dps.params.put("expression", expression);
        if (decimal != null) dps.params.put("decimal", decimal);
        assertEquals(expected, Placeholders.CALCULATOR.getReplacementFor(dps));
        assertEquals(expected, Placeholders.CALCULATOR.getReplacementFor(dps));
    }

    @Test
    void calculatorNeverUsesTheScientificNotation() {
        assertEquals("1" + "0".repeat(300), calculate("1e300"));
        assertEquals("0." + "0".repeat(299) + "1", calculate("1e-300"));
        Random random = new Random(42L);
        for (int i = 0; i < 5_000; i++) {
            double number = random.nextGaussian() * Math.pow(10.0D, random.nextInt(-320, 308));
            String text = calculate(Double.toString(number));
            assertEquals(number, Double.parseDouble(text));
            assertTrue(text.matches("-?\\d+(\\.\\d+)?"), text);
            // Without an exponent, Java's own text is the shortest one that still stands for exactly this number
            if (Double.toString(number).indexOf('E') < 0) assertEquals(Double.toString(number), text);
        }
    }

    private static String calculate(String expression) {
        return Placeholders.CALCULATOR.getReplacementFor(DeserializedPlaceholderString.of("calc", "expression", expression));
    }

    @Test
    void randomNumbers() {
        for (int i = 0; i < 200; i++) {
            int number = Integer.parseInt(Placeholders.RANDOM_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("random_number", "min", "3", "max", "1")));
            assertTrue((number >= 1) && (number <= 3));
        }
        assertNotNull(Placeholders.RANDOM_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("random_number", "min", "0", "max", "2147483647")));
        assertNull(Placeholders.RANDOM_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("random_number", "min", "1.5", "max", "3")));
        assertNull(Placeholders.RANDOM_NUMBER.getReplacementFor(DeserializedPlaceholderString.of("random_number", "min", "1")));
        assertTrue(Placeholders.RANDOM_NUMBER.isEvaluatedPerOccurrence(Placeholders.RANDOM_NUMBER.getDefaultPlaceholderString()));
    }

}
