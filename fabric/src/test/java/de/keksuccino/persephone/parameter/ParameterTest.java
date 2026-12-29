package de.keksuccino.persephone.parameter;

import de.keksuccino.persephone.file.type.MediaKind;
import de.keksuccino.persephone.text.TextKind;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParameterTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "\"", "a\"b"})
    void rejectsNamesThatBreakTheText(String name) {
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder(name, ParameterType.TEXT));
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.TEXT).legacyNames("b", name));
    }

    @Test
    void acceptsAllOtherNames() {
        Parameter parameter = Parameter.builder("some Name:1", ParameterType.TEXT).legacyNames("Ä", "old name").legacyNames("older").build();
        assertEquals("some Name:1", parameter.getName());
        assertEquals(List.of("Ä", "old name", "older"), parameter.getLegacyNames());
    }

    @Test
    void rejectsBrokenSettings() {
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.CHOICE).build());
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.LOOKUP).build());
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.INTEGER).range(1.0D, 0.0D).build());
        assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.TEXT).onlyWhen("b"));
        for (double scale : new double[]{0.0D, -0.0D, Double.NaN, Double.POSITIVE_INFINITY}) assertThrows(IllegalArgumentException.class, () -> Parameter.builder("a", ParameterType.DECIMAL).displayScale(scale));
    }

    @Test
    void hasUsefulDefaults() {
        Parameter parameter = Parameter.builder("a", ParameterType.TEXT).build();
        assertEquals("", parameter.getDefaultValue());
        assertFalse(parameter.isOptional());
        assertFalse(parameter.isHidden());
        assertEquals(TextKind.PLAIN, parameter.getTextKind());
        assertEquals(MediaKind.OTHER, parameter.getMediaKind());
        assertEquals(new KeyValueListFormat(",", ":"), parameter.getListFormat());
        assertNull(parameter.getLookup());
        assertEquals(ParameterLookups.SERVERS, Parameter.builder("a", ParameterType.SERVER_ADDRESS).build().getLookup());
        assertEquals(ParameterLookups.ELEMENTS, Parameter.builder("a", ParameterType.ELEMENT_ID).build().getLookup());
        assertTrue(Parameter.builder("a", ParameterType.TEXT).hidden().build().isOptional());
    }

    /**
     * Goes through all fields, so this also fails if a new one is missing in the copy, or here.
     */
    @Test
    void copiesKeepEverything() throws IllegalAccessException {
        Parameter minimal = Parameter.builder("minimal", ParameterType.TEXT).build();
        Parameter complete = createComplete();
        Parameter copy = complete.toBuilder().build();
        for (Field field : Parameter.class.getDeclaredFields()) {
            // The other ones only hold the parsed default value
            if (Modifier.isStatic(field.getModifiers()) || !Modifier.isPrivate(field.getModifiers())) continue;
            assertNotEquals(getValue(field, minimal), getValue(field, complete), () -> "createComplete() has to change " + field.getName());
            assertEquals(getValue(field, complete), getValue(field, copy), field.getName());
        }
    }

    @Test
    void buildersNeverChangeFinishedParameters() {
        Parameter.Builder builder = Parameter.builder("a", ParameterType.CHOICE).options("one");
        Parameter first = builder.build();
        Parameter second = builder.options("two").legacyNames("old").defaultValue("two").build();
        Parameter third = second.toBuilder().options("three").elementKinds("image").onlyWhen("b", "c").build();
        assertEquals(List.of("one"), getOptionValues(first));
        assertEquals(List.of(), first.getLegacyNames());
        assertEquals("", first.getDefaultValue());
        assertEquals(List.of("one", "two"), getOptionValues(second));
        assertEquals(List.of(), second.getConditions());
        assertEquals(List.of(), second.getElementKinds());
        assertEquals(List.of("one", "two", "three"), getOptionValues(third));
        assertThrows(UnsupportedOperationException.class, () -> third.getOptions().clear());
    }

    @Test
    void findsOptions() {
        Parameter parameter = createComplete();
        assertEquals("first", parameter.findOption("\tFIRST ").value());
        assertEquals("first", parameter.findOption("One").value());
        assertEquals("second", parameter.findOption("second").value());
        assertNull(parameter.findOption(""));
        assertNull(parameter.findOption("fir st"));
    }

    /**
     * Every setting has another value than in a new builder.
     */
    @NotNull
    private static Parameter createComplete() {
        return Parameter.builder("complete", ParameterType.CHOICE)
                .legacyNames("old")
                .option("first", "one")
                .option("second")
                .defaultValue("second")
                .example("first")
                .optional()
                .hidden()
                .range(1.0D, 2.0D)
                .step(0.5D)
                .unit(NumberUnit.TICKS)
                .displayScale(100.0D)
                .textKind(TextKind.MARKDOWN)
                .multiLine()
                .mediaKind(MediaKind.IMAGE)
                .lookup(Identifier.fromNamespaceAndPath("persephone_test", "complete"))
                .elementKinds("button")
                .listFormat(new KeyValueListFormat(";", "="))
                .relativeCoordinates()
                .onlyWhen("other", "a", "b")
                .typeWhen("other", "a", ParameterType.TEXT)
                .validator(text -> true)
                .localizationKey("persephone_test.complete")
                .build();
    }

    @Nullable
    private static Object getValue(@NotNull Field field, @NotNull Parameter parameter) throws IllegalAccessException {
        field.setAccessible(true);
        return field.get(parameter);
    }

    @NotNull
    private static List<String> getOptionValues(@NotNull Parameter parameter) {
        return parameter.getOptions().stream().map(ParameterOption::value).toList();
    }

}
