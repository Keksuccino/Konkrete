package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biomes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConditionInstanceBuilderTest {

    private static final Parameter TEXT = Parameter.builder("text", ParameterType.TEXT).legacyNames("old_text").build();
    private static final Parameter WHOLE = Parameter.builder("whole", ParameterType.INTEGER).defaultValue("7").build();
    private static final Parameter DECIMAL = Parameter.builder("decimal", ParameterType.DECIMAL).build();
    private static final Parameter SWITCH = Parameter.builder("switch", ParameterType.BOOLEAN).build();
    private static final Parameter DAY = Parameter.builder("day", ParameterType.CHOICE).options("monday", "tuesday").build();
    private static final Parameter DAYS = Parameter.builder("days", ParameterType.CHOICE).list().options("monday", "tuesday").build();
    private static final Parameter NUMBERS = Parameter.builder("numbers", ParameterType.INTEGER).list().build();
    private static final Parameter TEXTS = Parameter.builder("texts", ParameterType.TEXT).list().build();
    private static final Parameter DECIMALS = Parameter.builder("decimals", ParameterType.DECIMAL).list().build();
    /** A number normally, but a boolean while the switch is on. */
    private static final Parameter CHANGING = Parameter.builder("changing", ParameterType.DECIMAL).typeWhen("switch", "true", ParameterType.BOOLEAN).build();
    /** Not registered, because builders also have to work in constants that get created before that. */
    private static final Condition CONDITION = SimpleCondition.builder("persephone_test_builder", Availability.EVERYWHERE, (values, context) -> true).parameter(TEXT).parameter(WHOLE).parameter(DECIMAL).parameter(SWITCH).parameter(DAY).parameter(DAYS).parameter(NUMBERS).parameter(TEXTS).parameter(DECIMALS).parameter(CHANGING).build();

    @Test
    void writesValuesTheWayParametersReadThem() {
        ParameterValues values = builder().set(TEXT, "{\"placeholder\":\"x\"}").set(WHOLE, 5.0D).set(DECIMAL, 0.1D).set(SWITCH, true).set(DAY, DayOfWeek.TUESDAY).setList(DAYS, DayOfWeek.MONDAY, DayOfWeek.TUESDAY).setList(NUMBERS, 1, -15).setList(TEXTS, "a", "b c").build().getValues();
        assertEquals("{\"placeholder\":\"x\"}", values.getString(TEXT));
        assertEquals(5, values.getInt(WHOLE));
        assertEquals(0.1D, values.getDouble(DECIMAL));
        assertTrue(values.getBoolean(SWITCH));
        assertEquals("tuesday", values.getValidChoice(DAY));
        assertEquals(List.of("monday", "tuesday"), values.getStrings(DAYS));
        assertEquals(List.of("1", "-15"), values.getStrings(NUMBERS));
        assertEquals(List.of("a", "b c"), values.getStrings(TEXTS));
    }

    @Test
    void writesEveryKindOfNumberAndId() {
        assertEquals("0.1", builder().set(DECIMAL, 0.1F).build().getValue("decimal"));
        assertEquals("3", builder().set(DECIMAL, 3).build().getValue("decimal"));
        assertEquals("0.5, 2", builder().setList(DECIMALS, 0.5D, 2).build().getValue("decimals"));
        assertEquals("a, b", builder().setList(TEXTS, List.of("a", "b")).build().getValue("texts"));
        assertEquals("minecraft:desert", builder().set(TEXT, Biomes.DESERT).build().getValue("text"));
        assertEquals("mymod:x", builder().set(TEXT, Identifier.fromNamespaceAndPath("mymod", "x")).build().getValue("text"));
    }

    @Test
    void usesTheRealNameOfParameters() {
        Parameter old = Parameter.builder("old_text", ParameterType.TEXT).build();
        assertEquals(Map.of("text", "a"), builder().set(old, "a").build().getValues().params);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, Integer.MAX_VALUE, Long.MIN_VALUE})
    void keepsWholeNumbersExact(long number) {
        assertEquals(number, builder().set(WHOLE, number).build().getValues().getLong(WHOLE));
    }

    @Test
    void mistakesInCodeFailRightAway() {
        Parameter unknown = Parameter.builder("unknown", ParameterType.TEXT).build();
        assertThrows(IllegalArgumentException.class, () -> builder().set(unknown, "x"));
        assertThrows(IllegalArgumentException.class, () -> builder().setList(unknown, 1));
        assertThrows(IllegalArgumentException.class, () -> builder().setList(WHOLE, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> builder().set(DAY, DayOfWeek.SUNDAY));
        assertThrows(IllegalArgumentException.class, () -> builder().setList(DAYS, DayOfWeek.MONDAY, DayOfWeek.SUNDAY));
        assertThrows(IllegalArgumentException.class, () -> builder().set(DECIMAL, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> builder().set(DECIMAL, Float.NEGATIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> builder().setList(TEXTS, "a", null));
    }

    /** Without that, the condition would silently use the default value. */
    @Test
    void valuesOfTheWrongTypeFailRightAway() {
        assertThrows(IllegalArgumentException.class, () -> builder().set(WHOLE, 2.5D));
        assertThrows(IllegalArgumentException.class, () -> builder().set(WHOLE, true));
        assertThrows(IllegalArgumentException.class, () -> builder().set(SWITCH, 1));
        assertThrows(IllegalArgumentException.class, () -> builder().set(DAY, 1));
        assertThrows(IllegalArgumentException.class, () -> builder().setList(NUMBERS, 1.5D));
        assertDoesNotThrow(() -> builder().set(CHANGING, 1.5D).set(CHANGING, true));
        assertThrows(IllegalArgumentException.class, () -> builder().set(CHANGING, DayOfWeek.MONDAY));
    }

    /** A condition that someone forgot to register must never open doors, also not for negated instances. */
    @Test
    void neverMetUntilTheConditionGetsRegistered() {
        Condition late = SimpleCondition.builder("persephone_test_registered_late", Availability.EVERYWHERE, (values, context) -> values.getInt(WHOLE) == 5).parameter(WHOLE).build();
        ConditionInstance instance = ConditionInstance.builder(late).set(WHOLE, 5).build();
        for (ConditionInstance changed : List.of(instance, instance.negate(), instance.duplicate(), instance.withValue("whole", "5"), instance.withIdentifier("x"), ConditionInstance.createDefault(late))) {
            assertEquals(ConditionResult.NOT_MET, changed.check(ConditionContext.DEFAULT));
        }
        ConditionRegistry.register(TestConditions.MOD_ID, late);
        assertTrue(instance.isMet());
        assertFalse(instance.negate().isMet());
    }

    @Test
    void parametersThatDontGetSetAreMissing() {
        ConditionInstance instance = builder().set(SWITCH, false).build();
        assertEquals(Map.of("switch", "false"), instance.getValues().params);
        assertEquals(7, instance.getValues().getInt(WHOLE));
    }

    @Test
    void canGetReused() {
        ConditionInstance.Builder builder = builder().set(WHOLE, 1);
        ConditionInstance first = builder.build();
        ConditionInstance second = builder.set(WHOLE, 2).negated().build();
        assertEquals("1", first.getValue("whole"));
        assertFalse(first.isNegated());
        assertEquals("2", second.getValue("whole"));
        assertTrue(second.isNegated());
        assertNotEquals(first.getIdentifier(), second.getIdentifier());
    }

    @NotNull
    private static ConditionInstance.Builder builder() {
        return ConditionInstance.builder(CONDITION);
    }

}
