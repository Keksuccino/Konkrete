package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParameterValuesTest {

    private static final String NAME = "value";
    private static final Parameter INTEGER = Parameter.builder(NAME, ParameterType.INTEGER).range(0.0D, 10.0D).defaultValue("7").build();
    private static final Parameter DECIMAL = Parameter.builder(NAME, ParameterType.DECIMAL).range(0.0D, 10.0D).defaultValue(" 7.5 ").build();
    private static final Parameter BOOLEAN = Parameter.builder(NAME, ParameterType.BOOLEAN).defaultValue(" TRUE").build();
    private static final Parameter CHOICE = Parameter.builder(NAME, ParameterType.CHOICE).option("current").option("max", "maximum", "limit").defaultValue("Maximum").build();
    private static final Parameter TEXT = Parameter.builder(NAME, ParameterType.TEXT).defaultValue("default").build();
    /** Has no default value, so the getters for numbers return 0 for invalid values, and the one for booleans returns FALSE. */
    private static final Parameter NO_DEFAULT = Parameter.builder(NAME, ParameterType.TEXT).build();

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"5,5", " 5 ,5", "'\t5\n',5", "'\r\n5',5", "'1 0\t0\n0',1000", "+5,5", "- 5,-5", "-0,0", "007,7", "99,99", "2147483647,2147483647", "-2147483648,-2147483648"})
    void readsWholeNumbers(String text, int expected) {
        ParameterValues values = of(text);
        assertEquals(expected, values.getInt(INTEGER));
        assertEquals(expected, values.tryGetInt(INTEGER));
        assertEquals(expected, values.getInt(NAME, 3));
        assertEquals(expected, values.getLong(INTEGER));
        assertEquals(expected, values.tryGetLong(INTEGER));
        assertEquals(expected, values.getLong(NAME, 3L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n", "2.5", "5.0", "5.", ".0", ".", "-", "+", "--5", "+-5", "5.0.0", "5,0", "1e3", "5f", "0x10", "NaN", "Infinity", "five", "$$value", "9223372036854775808", "-9223372036854775809"})
    void fallsBackForInvalidWholeNumbers(String text) {
        assertHasNoWholeNumber(of(text));
    }

    @Test
    void readsBigWholeNumbersOnlyAsLongs() {
        ParameterValues tooBig = of(" 2147483648 ");
        assertNull(tooBig.tryGetInt(INTEGER));
        assertEquals(7, tooBig.getInt(INTEGER));
        assertEquals(3, tooBig.getInt(NAME, 3));
        assertEquals(2147483648L, tooBig.getLong(INTEGER));
        assertEquals(2147483648L, tooBig.tryGetLong(INTEGER));
        assertNull(of("-2147483649").tryGetInt(INTEGER));
        assertEquals(Long.MAX_VALUE, of("9223372036854775807").getLong(INTEGER));
        assertEquals(Long.MIN_VALUE, of("-9223372036854775808").getLong(INTEGER));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"2.5,2.5", "'\n- 2 . 5\t',-2.5", "+.5,0.5", "5.,5", "1e3,1000", " 1 E-3 ,0.001", "99,99", "1e-999,0", "-0,-0", " 5.0 ,5"})
    void readsDecimalNumbers(String text, double expected) {
        ParameterValues values = of(text);
        assertEquals(expected, values.getDouble(DECIMAL));
        assertEquals(expected, values.tryGetDouble(DECIMAL));
        assertEquals(expected, values.getDouble(NAME, 3.0D));
        assertEquals((float) expected, values.getFloat(DECIMAL));
        assertEquals((float) expected, values.tryGetFloat(DECIMAL));
        assertEquals((float) expected, values.getFloat(NAME, 3.0F));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t\n", ".", "-", "2,5", "1e", "NaN", " NaN ", "Infinity", "-Infinity", "1e999", "-1e999", "zwei"})
    void fallsBackForInvalidDecimalNumbers(String text) {
        assertHasNoDecimalNumber(of(text));
    }

    @Test
    void numbersTooBigForFloatsAreStillDoubles() {
        ParameterValues values = of("1e39");
        assertEquals(1.0E39D, values.getDouble(DECIMAL));
        assertEquals(7.5F, values.getFloat(DECIMAL));
        assertEquals(3.0F, values.getFloat(NAME, 3.0F));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"true,true", " TRUE,true", "'\ttr ue\n',true", "false,false", "False ,false"})
    void readsBooleans(String text, boolean expected) {
        ParameterValues values = of(text);
        assertEquals(expected, values.getBoolean(BOOLEAN));
        assertEquals(expected, values.tryGetBoolean(BOOLEAN));
        assertEquals(expected, values.getBoolean(NAME, !expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "yes", "1", "on", "truee", "\"true\""})
    void fallsBackForInvalidBooleans(String text) {
        assertHasNoBoolean(of(text));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"current,current", "'\tCURRENT\n',current", "max,max", " Maximum ,max", "LIMIT,max"})
    void readsChoicesAsTheirRealValue(String text, String expected) {
        assertEquals(expected, of(text).getChoice(CHOICE));
        assertEquals(expected, of(text).tryGetChoice(CHOICE));
        // The value itself never changes
        assertEquals(text, of(text).getString(CHOICE));
    }

    @Test
    void fallsBackForInvalidChoices() {
        Parameter noDefault = Parameter.builder(NAME, ParameterType.CHOICE).options("current", "max").build();
        for (String text : new String[]{null, "", " ", "cur rent", "maxi"}) {
            assertNull(of(text).tryGetChoice(CHOICE), text);
            assertEquals("max", of(text).getChoice(CHOICE), text);
            assertEquals("current", of(text).getChoice(noDefault), text);
        }
    }

    @Test
    void missingValuesAreNotEmptyOnes() {
        ParameterValues missing = new ParameterValues();
        assertNull(missing.getValue(TEXT));
        assertNull(missing.getValue(NAME));
        assertEquals("default", missing.getString(TEXT));
        assertEquals("", missing.getString(NO_DEFAULT));
        assertEquals("fallback", missing.getString(NAME, "fallback"));
        assertHasNoWholeNumber(missing);
        assertHasNoDecimalNumber(missing);
        assertHasNoBoolean(missing);
        for (String text : new String[]{"", " \n"}) {
            ParameterValues values = of(text);
            assertEquals(text, values.getValue(TEXT));
            assertEquals(text, values.getValue(NAME));
            assertEquals(text, values.getString(TEXT));
            assertEquals(text, values.getString(NAME, "fallback"));
        }
    }

    @Test
    void copiesTheValues() {
        Map<String, String> original = new HashMap<>(Map.of(NAME, "5"));
        ParameterValues values = new ParameterValues(original);
        original.put(NAME, "6");
        assertEquals(5, values.getInt(INTEGER));
        assertTrue(new ParameterValues().params.isEmpty());
    }

    private static void assertHasNoWholeNumber(@NotNull ParameterValues values) {
        assertNull(values.tryGetInt(INTEGER));
        assertEquals(7, values.getInt(INTEGER));
        assertEquals(0, values.getInt(NO_DEFAULT));
        assertEquals(3, values.getInt(NAME, 3));
        assertNull(values.tryGetLong(INTEGER));
        assertEquals(7L, values.getLong(INTEGER));
        assertEquals(0L, values.getLong(NO_DEFAULT));
        assertEquals(3L, values.getLong(NAME, 3L));
    }

    private static void assertHasNoDecimalNumber(@NotNull ParameterValues values) {
        assertNull(values.tryGetDouble(DECIMAL));
        assertEquals(7.5D, values.getDouble(DECIMAL));
        assertEquals(0.0D, values.getDouble(NO_DEFAULT));
        assertEquals(3.0D, values.getDouble(NAME, 3.0D));
        assertEquals(7.5F, values.getFloat(DECIMAL));
        assertEquals(0.0F, values.getFloat(NO_DEFAULT));
        assertEquals(3.0F, values.getFloat(NAME, 3.0F));
    }

    private static void assertHasNoBoolean(@NotNull ParameterValues values) {
        assertNull(values.tryGetBoolean(BOOLEAN));
        assertEquals(true, values.getBoolean(BOOLEAN));
        assertEquals(false, values.getBoolean(NO_DEFAULT));
        assertEquals(true, values.getBoolean(NAME, true));
        assertEquals(false, values.getBoolean(NAME, false));
    }

    /**
     * @param text NULL if the value should be missing.
     */
    @NotNull
    private static ParameterValues of(@Nullable String text) {
        return (text != null) ? new ParameterValues(Map.of(NAME, text)) : new ParameterValues();
    }

}
