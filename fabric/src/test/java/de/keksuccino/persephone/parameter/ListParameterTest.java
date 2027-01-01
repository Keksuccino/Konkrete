package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests parameters with {@link Parameter.Builder#list()}.
 */
class ListParameterTest {

    private static final String NAME = "value";
    private static final Parameter TEXTS = builder(ParameterType.TEXT).defaultValue("a, b").build();
    private static final Parameter NUMBERS = builder(ParameterType.INTEGER).range(0.0D, 10.0D).defaultValue("7,8").build();
    private static final Parameter CHOICES = builder(ParameterType.CHOICE).defaultValue("max").build();
    private static final Set<ParameterType> SUPPORTED_TYPES = EnumSet.of(ParameterType.TEXT, ParameterType.INTEGER, ParameterType.DECIMAL, ParameterType.CHOICE, ParameterType.LOOKUP, ParameterType.SERVER_ADDRESS);

    @Test
    void readsEntries() {
        assertEquals(List.of("fabric-api", "so dium", "fabric-api"), of(" fabric-api,,so dium\n, \t,fabric-api,").getStrings(TEXTS));
        assertEquals(List.of("single"), of("single").getStrings(TEXTS));
        assertEquals(List.of(1.0D, 15.0D, -2.5D, 99.0D), of("1,1 5, -2.5,x,NaN,1e999,99").getDoubles(NUMBERS));
        assertEquals(List.of("max", "current", "max"), of("MAXIMUM, current,unknown, max ").getChoices(CHOICES));
        assertThrows(UnsupportedOperationException.class, () -> of("a").getStrings(TEXTS).clear());
    }

    @Test
    void onlyMissingValuesBecomeTheDefaultOnes() {
        assertEquals(List.of("a", "b"), of(null).getStrings(TEXTS));
        assertEquals(List.of(7.0D, 8.0D), of(null).getDoubles(NUMBERS));
        assertEquals(List.of("max"), of(null).getChoices(CHOICES));
        assertTrue(of(null).containsString(TEXTS, "b"));
        assertTrue(of(null).containsNumber(NUMBERS, 8.0D));
        assertTrue(of(null).containsChoice(CHOICES, "max"));
        for (String value : List.of("", " ", " , ,", "garbage, x")) {
            assertEquals(List.of(), of(value).getDoubles(NUMBERS), value);
            assertEquals(List.of(), of(value).getChoices(CHOICES), value);
            assertFalse(of(value).containsNumber(NUMBERS, 7.0D), value);
            assertFalse(of(value).containsChoice(CHOICES, "max"), value);
        }
        assertEquals(List.of(), of(" ,").getStrings(TEXTS));
        // Without a default value, nothing is in the list
        assertEquals(List.of(), of(null).getChoices(builder(ParameterType.CHOICE).build()));
    }

    @Test
    void findsEntriesWithoutReadingAll() {
        ParameterValues texts = of("ab, a b ,c");
        for (String text : List.of("ab", "a b", "c")) assertTrue(texts.containsString(TEXTS, text), text);
        for (String text : List.of("", "a", "b", "AB", " c", "ab, a b")) assertFalse(texts.containsString(TEXTS, text), text);
        ParameterValues numbers = of("x, 05,2. 5,-0");
        for (double number : new double[]{5.0D, 2.5D, 0.0D}) assertTrue(numbers.containsNumber(NUMBERS, number));
        for (double number : new double[]{2.0D, 7.0D, Double.NaN}) assertFalse(numbers.containsNumber(NUMBERS, number));
        ParameterValues choices = of("x, Maximum ");
        assertTrue(choices.containsChoice(CHOICES, "max"));
        // These never come out of getChoices
        for (String choice : List.of("current", "maximum", "MAX", "x", "")) assertFalse(choices.containsChoice(CHOICES, choice), choice);
    }

    @Test
    void failsIfTheParameterDoesNotFit() {
        Parameter single = Parameter.builder(NAME, ParameterType.CHOICE).options("max").build();
        assertThrows(IllegalArgumentException.class, () -> of("max").getStrings(single));
        assertThrows(IllegalArgumentException.class, () -> of("max").getChoices(single));
        assertThrows(IllegalArgumentException.class, () -> of("max").containsNumber(single, 1.0D));
        assertThrows(IllegalArgumentException.class, () -> of("max").getChoices(TEXTS));
        assertThrows(IllegalArgumentException.class, () -> of("max").containsChoice(TEXTS, "max"));
    }

    @ParameterizedTest
    @EnumSource
    void onlySomeTypesWork(ParameterType type) {
        Parameter.Builder other = Parameter.builder(NAME, ParameterType.TEXT).options("max").lookup(ParameterLookups.ITEMS).typeWhen("other", "a", type).list();
        if (SUPPORTED_TYPES.contains(type)) {
            assertTrue(builder(type).build().isList());
            assertTrue(other.build().isList());
        } else {
            assertThrows(IllegalArgumentException.class, builder(type)::build);
            assertThrows(IllegalArgumentException.class, other::build);
        }
    }

    @Test
    void rejectsSettingsThatNeverWork() {
        for (String option : List.of("a,b", "", " ")) {
            assertThrows(IllegalArgumentException.class, () -> builder(ParameterType.CHOICE).option(option).build(), option);
            assertThrows(IllegalArgumentException.class, () -> builder(ParameterType.CHOICE).option("other", option).build(), option);
        }
        for (String defaultValue : List.of("1,x", "1,11", " , ")) assertThrows(IllegalArgumentException.class, () -> NUMBERS.toBuilder().defaultValue(defaultValue).build(), defaultValue);
    }

    @Test
    void everyEntryHasToBeValid() {
        for (String value : List.of("1", " 1 ,10", "0,,5,")) assertTrue(NUMBERS.isValid(value), value);
        for (String value : List.of("1,11", "-1,5", "1,x", "2.5", "1;2")) assertFalse(NUMBERS.isValid(value), value);
        assertTrue(CHOICES.isValid("Maximum, CURRENT"));
        assertFalse(CHOICES.isValid("max, min"));
        assertTrue(TEXTS.isValid("1, 2", ParameterType.INTEGER));
        assertFalse(TEXTS.isValid("1, x", ParameterType.INTEGER));
        Parameter validated = builder(ParameterType.TEXT).validator(text -> text.length() == 1).build();
        assertTrue(validated.isValid("a, b ,c"));
        assertFalse(validated.isValid("a, bc"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", ",", " ,\n, "})
    void listsWithoutEntriesAreMissing(String value) {
        for (ParameterType type : SUPPORTED_TYPES) {
            Parameter required = builder(type).build();
            assertTrue(required.isMissing(value, type), type.toString());
            assertFalse(required.isValid(value), type.toString());
            assertTrue(required.toBuilder().optional().build().isValid(value), type.toString());
            assertEquals(value, required.getDisplayText(value), type.toString());
        }
        assertFalse(TEXTS.isMissing(value + "a", ParameterType.TEXT));
    }

    @Test
    void showsEveryEntry() {
        assertEquals("80, 7, x", builder(ParameterType.DECIMAL).displayScale(100.0D).build().getDisplayText("0.80,, 0.07 ,x"));
        // There are no translations for the options
        assertEquals("Max, Current, unknown", CHOICES.getDisplayText("maximum,CURRENT,unknown"));
        assertEquals("1.50, 2", TEXTS.getDisplayText("1.50,2"));
        assertEquals("1.5, 2", TEXTS.getDisplayText("1.50,2", ParameterType.DECIMAL));
    }

    @NotNull
    private static Parameter.Builder builder(@NotNull ParameterType type) {
        Parameter.Builder builder = Parameter.builder(NAME, type).list();
        return switch (type) {
            case CHOICE -> builder.option("current").option("max", "maximum");
            case LOOKUP -> builder.lookup(ParameterLookups.ITEMS);
            default -> builder;
        };
    }

    /**
     * @param value NULL if the value should be missing.
     */
    @NotNull
    private static ParameterValues of(@Nullable String value) {
        return (value != null) ? new ParameterValues(Map.of(NAME, value)) : new ParameterValues();
    }

}
