package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.condition.Condition;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.condition.NumberComparison;
import de.keksuccino.persephone.condition.TextComparison;
import de.keksuccino.persephone.level.StructurePrecision;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.biome.Biomes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the methods of {@link Conditions} and {@link ClientConditions} that create instances.
 */
class ConditionMethodsTest {

    /** The methods that don't have the name of their condition, because they already decide one of its values. */
    private static final Map<String, String> OTHER_NAMES = Map.of("isBlockInTag", "isInTag", "isItemInTag", "isInTag", "isLeftMouseButtonPressed", "isMouseButtonPressed", "isRightMouseButtonPressed", "isMouseButtonPressed", "isMiddleMouseButtonPressed", "isMouseButtonPressed");
    /** Texts that the values have to look like. All other ones accept everything. */
    private static final Map<String, String> TEXTS = Map.of("isKeyPressed", "key.keyboard.g", "isNumber", "5.5");

    @BeforeAll
    static void register() {
        BuiltInConditions.register();
    }

    @Test
    void everyConditionHasAMethodWithItsName() {
        Set<String> expected = BuiltInConditions.getAll().stream().map(condition -> toMethodName(condition.getIdentifier())).collect(Collectors.toCollection(TreeSet::new));
        Set<String> names = methods().map(method -> OTHER_NAMES.getOrDefault(method.getName(), method.getName())).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(expected, names);
    }

    @Test
    void methodsCreateValidInstancesOfTheirCondition() {
        methods().forEach(method -> {
            ConditionInstance instance = call(method);
            assertEquals(OTHER_NAMES.getOrDefault(method.getName(), method.getName()), toMethodName(instance.getConditionIdentifier()));
            assertEquals(List.of(), instance.findProblems(), method + " creates " + instance);
            assertFalse(instance.isNegated());
        });
    }

    /** A parameter that a method forgets would silently have its default value. Only the time zone can be missing. */
    @Test
    void methodsSetAllParameters() {
        methods().forEach(method -> {
            ConditionInstance instance = call(method);
            Condition condition = Objects.requireNonNull(instance.getCondition());
            Set<String> expected = ConditionRegistry.getParameters(condition).getNames().stream().filter(name -> !name.equals("timezone")).collect(Collectors.toSet());
            assertEquals(expected, instance.getValues().params.keySet(), method.toString());
        });
    }

    /** The other tests don't notice if a method swaps its arguments. */
    @Test
    void valuesBelongToTheRightParameter() {
        assertValues(Conditions.isText("a", TextComparison.CONTAINS, "b"), "mode", "contains", "text", "a", "compare_with", "b");
        assertValues(Conditions.isNumber("1", NumberComparison.SMALLER_THAN_OR_EQUALS, 2.5D), "mode", "smaller_than_or_equals", "number", "1", "compare_with", "2.5");
        assertValues(Conditions.isBlockInTag("a", "b"), "type", "block", "key", "a", "tag", "b");
        assertValues(Conditions.isBlockInTag("a", BlockTags.LOGS), "type", "block", "key", "a", "tag", "minecraft:logs");
        assertValues(Conditions.isItemInTag("a", "b"), "type", "item", "key", "a", "tag", "b");
        assertValues(Conditions.isItemInTag("a", ItemTags.PLANKS), "type", "item", "key", "a", "tag", "minecraft:planks");
        assertValues(Conditions.isPlayerInStructure("a", StructurePrecision.CHUNK), "structure", "a", "precision", "chunk");
        assertValues(Conditions.isEntityNearby(EntityTypes.CREEPER, 5), "entity", "minecraft:creeper", "radius", "5");
        assertValues(ClientConditions.isGuiScale(NumberComparison.BIGGER_THAN, 1.5D), "mode", "bigger_than", "scale", "1.5");
        assertValues(ClientConditions.isLeftMouseButtonPressed(), "button", "left");
        assertValues(ClientConditions.isRightMouseButtonPressed(), "button", "right");
        assertValues(ClientConditions.isMiddleMouseButtonPressed(), "button", "middle");
        assertValues(Conditions.isRealtimeWeekDay(DayOfWeek.SUNDAY, DayOfWeek.MONDAY), "week_day", "sunday, monday");
    }

    @Test
    void allEnumConstantsAreOptions() {
        methods().filter(method -> Arrays.stream(method.getParameterTypes()).anyMatch(ConditionMethodsTest::isEnum)).forEach(method -> {
            int count = Arrays.stream(method.getParameterTypes()).filter(ConditionMethodsTest::isEnum).findFirst().map(type -> (type.isArray() ? type.getComponentType() : type).getEnumConstants().length).orElseThrow();
            for (int i = 0; i < count; i++) assertEquals(List.of(), call(method, i).findProblems(), method.toString());
        });
    }

    /** Minecraft would say that an unregistered entity is a pig. */
    @Test
    void thingsWithoutIdFail() {
        EntityType<?> entity = TestInstances.allocate(EntityType.class);
        assertThrows(IllegalArgumentException.class, () -> Conditions.isEntityNearby(entity, 5));
        assertThrows(IllegalArgumentException.class, () -> Conditions.isEffectActive(Holder.direct(MobEffects.SPEED.value())));
        assertThrows(IllegalArgumentException.class, () -> ClientConditions.isKeyPressed(InputConstants.UNKNOWN));
        assertThrows(NullPointerException.class, () -> Conditions.isLanguage(null));
        assertThrows(NullPointerException.class, () -> Conditions.isModLoaded("minecraft", null));
    }

    /** Dedicated servers don't have the conditions of the client, and must not ignore them like the ones of missing mods. */
    @Test
    void clientConditionsHaveTheirOwnClass() {
        Set<String> clientIdentifiers = new TreeSet<>();
        for (Condition condition : BuiltInConditions.getAll()) {
            boolean client = methodsOf(ClientConditions.class).anyMatch(method -> call(method).getCondition() == condition);
            assertEquals(condition.isClientOnly(), client, condition.getIdentifier());
            if (client) clientIdentifiers.add(condition.getIdentifier());
            if (client) clientIdentifiers.addAll(condition.getLegacyIdentifiers());
        }
        assertEquals(clientIdentifiers, new TreeSet<>(Conditions.CLIENT_ONLY));
        // All conditions are registered in tests, so only an unknown one shows if the instance itself knows the mod
        assertEquals(Persephone.MOD_ID, BuiltInCondition.createInstance("persephone_test_missing").getModId());
    }

    private static void assertValues(@NotNull ConditionInstance instance, @NotNull String... namesAndValues) {
        assertEquals(ConditionInstance.of(instance.getConditionIdentifier(), namesAndValues).getValues().params, instance.getValues().params);
    }

    private static boolean isEnum(@NotNull Class<?> type) {
        return type.isArray() ? type.getComponentType().isEnum() : type.isEnum();
    }

    @NotNull
    private static Stream<Method> methods() {
        return Stream.concat(methodsOf(Conditions.class), methodsOf(ClientConditions.class));
    }

    @NotNull
    private static Stream<Method> methodsOf(@NotNull Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).filter(method -> Modifier.isPublic(method.getModifiers()) && (method.getReturnType() == ConditionInstance.class));
    }

    @NotNull
    private static ConditionInstance call(@NotNull Method method) {
        return call(method, 0);
    }

    /**
     * @param number Leads to other numbers and enum constants.
     */
    @NotNull
    private static ConditionInstance call(@NotNull Method method, int number) {
        Object[] arguments = new Object[method.getParameterCount()];
        for (int i = 0; i < arguments.length; i++) arguments[i] = createArgument(method, method.getParameterTypes()[i], number);
        return assertDoesNotThrow(() -> (ConditionInstance) method.invoke(null, arguments), method.toString());
    }

    @NotNull
    private static Object createArgument(@NotNull Method method, @NotNull Class<?> type, int number) {
        if (type.isArray()) {
            Object array = Array.newInstance(type.getComponentType(), 2);
            for (int i = 0; i < 2; i++) Array.set(array, i, createArgument(method, type.getComponentType(), number + i));
            return array;
        }
        if (type == String.class) return TEXTS.getOrDefault(method.getName(), "minecraft:stone");
        if (type == int.class) return number + 1;
        if (type == double.class) return number + 1.5D;
        if (type.isEnum()) return type.getEnumConstants()[number % type.getEnumConstants().length];
        if (type == ResourceKey.class) return Biomes.DESERT;
        if (type == Holder.class) return MobEffects.SPEED;
        if (type == EntityType.class) return EntityTypes.PIG;
        if (type == TagKey.class) return BlockTags.LOGS;
        if (type == InputConstants.Key.class) return InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G);
        return fail("There is no value for the type " + type + " of " + method);
    }

    /**
     * @return Like {@code isPlayerInBiome} for {@code is_player_in_biome}.
     */
    @NotNull
    private static String toMethodName(@NotNull String identifier) {
        StringBuilder name = new StringBuilder();
        for (String word : identifier.split("_")) name.append(name.isEmpty() ? word : (Character.toUpperCase(word.charAt(0)) + word.substring(1)));
        return name.toString();
    }

}
