package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.TestPlaceholders;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.threading.MainThread;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ConditionInstanceTest {

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    // ---------------------------------------- Checking ----------------------------------------

    @Test
    void negatedInstancesAreMetWhileTheConditionIsnt() {
        assertTrue(TestConditions.met().isMet());
        assertFalse(TestConditions.met().negate().isMet());
        assertTrue(TestConditions.notMet().negate().isMet());
    }

    @Test
    void failingConditionsAreNeverMet() {
        assertEquals(ConditionResult.NOT_MET, TestConditions.failing().check(ConditionContext.DEFAULT));
        assertEquals(ConditionResult.NOT_MET, TestConditions.failing().negate().check(ConditionContext.DEFAULT));
    }

    @Test
    void conditionsGetTheirInstanceAndTheContext() {
        ConditionInstance instance = TestConditions.counting("instance_context", true);
        instance.isMet();
        assertSame(instance, TestConditions.lastCheck("instance_context").context().getInstance());
        ConditionContext defaultContext = TestConditions.lastCheck("instance_context").context();
        instance.isMet();
        assertSame(defaultContext, TestConditions.lastCheck("instance_context").context());
        LocalVariables variables = LocalVariables.of("name", () -> "value");
        instance.isMet(ConditionContext.of(variables));
        assertSame(instance, TestConditions.lastCheck("instance_context").context().getInstance());
        assertSame(variables, TestConditions.lastCheck("instance_context").context().getVariables());
    }

    @Test
    void mainThreadConditionsAreNeverMetInOtherThreads() {
        MainThread.setSide(new MainThread.Side(true, () -> false));
        assertEquals(ConditionResult.NOT_MET, ConditionInstance.of(TestConditions.MAIN_THREAD_ONLY).check(ConditionContext.DEFAULT));
        assertEquals(ConditionResult.NOT_MET, ConditionInstance.of(TestConditions.MAIN_THREAD_ONLY).negate().check(ConditionContext.DEFAULT));
        MainThread.setSide(new MainThread.Side(true, () -> true));
        assertTrue(ConditionInstance.of(TestConditions.MAIN_THREAD_ONLY).isMet());
    }

    @Test
    void clientConditionsAreNeverMetOnDedicatedServers() {
        MainThread.setSide(new MainThread.Side(false, () -> true));
        assertFalse(ConditionInstance.of(TestConditions.CLIENT_ONLY).isMet());
        assertFalse(ConditionInstance.of(TestConditions.CLIENT_ONLY).negate().isMet());
        MainThread.setSide(new MainThread.Side(true, () -> true));
        assertTrue(ConditionInstance.of(TestConditions.CLIENT_ONLY).isMet());
    }

    @Test
    void assumedInstancesCountAsMetOnlyInsideTheTestAndInTheSameThread() throws InterruptedException {
        ConditionInstance instance = TestConditions.notMet();
        ConditionInstance other = TestConditions.notMet();
        AtomicReference<Boolean> otherThread = new AtomicReference<>();
        assertTrue(instance.testAssumingMet(() -> {
            assertFalse(other.isMet());
            assertTrue(instance.testAssumingMet(instance::isMet));
            Thread thread = new Thread(() -> otherThread.set(instance.isMet()));
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException ex) {
                throw new IllegalStateException(ex);
            }
            return instance.isMet();
        }));
        assertEquals(Boolean.FALSE, otherThread.get());
        assertFalse(instance.isMet());
        assertThrows(IllegalStateException.class, () -> instance.testAssumingMet(() -> {
            throw new IllegalStateException();
        }));
        assertFalse(instance.isMet());
    }

    /** Assumed instances must never stand in the way of the outermost group, no matter how the groups around them work. */
    @Test
    void assumedInstancesHelpEveryKindOfGroup() {
        for (ConditionInstance instance : List.of(TestConditions.met(), TestConditions.notMet(), TestConditions.met().negate())) {
            for (ConditionGroup group : List.of(ConditionGroup.allOf(instance), ConditionGroup.anyOf(instance, TestConditions.notMet()), ConditionGroup.noneOf(instance), ConditionGroup.noneOf(ConditionGroup.allOf(instance)), ConditionGroup.noneOf(ConditionGroup.noneOf(instance)))) {
                assertTrue(instance.testAssumingMet(group::isMet), group.toString());
            }
            assertFalse(instance.testAssumingMet(ConditionGroup.noneOf(instance, TestConditions.met())::isMet));
        }
    }

    /** As long as nobody knows the result, something must not show up because of it, and the opposite must not show up either. */
    @Test
    void loadingConditionsAreNeverMet() {
        ConditionInstance instance = ConditionInstance.of(TestConditions.LOADING, "loading", "true");
        for (ConditionInstance loading : List.of(instance, instance.negate())) {
            for (ConditionNode node : List.of(loading, ConditionGroup.allOf(loading), ConditionGroup.anyOf(loading), ConditionGroup.noneOf(loading), ConditionGroup.noneOf(ConditionGroup.allOf(loading)), ConditionGroup.noneOf(ConditionGroup.noneOf(loading)))) {
                assertEquals(ConditionResult.NOT_MET, node.check(ConditionContext.DEFAULT), node.toString());
            }
        }
        assertTrue(ConditionGroup.anyOf(instance, TestConditions.met()).isMet());
        assertTrue(instance.withValue("loading", "false").isMet());
        assertFalse(instance.withValue("loading", "false").negate().isMet());
    }

    // ---------------------------------------- Values ----------------------------------------

    @Test
    void placeholdersGetReplacedForEveryCheck() {
        ConditionInstance instance = ConditionInstance.of(TestConditions.RESULT, "result", TestPlaceholders.value("condition_instance_value"));
        for (boolean met : new boolean[]{true, false, true}) {
            TestPlaceholders.setValue("condition_instance_value", String.valueOf(met));
            PlaceholderParser.clearCachedResults();
            assertEquals(met, instance.isMet());
        }
        assertEquals(TestPlaceholders.value("condition_instance_value"), instance.getValue("result"));
    }

    @Test
    void variablesOfTheContextWorkInValues() {
        ConditionInstance instance = ConditionInstance.of(TestConditions.RESULT, "result", "$$is_met");
        assertFalse(instance.isMet());
        assertTrue(instance.isMet(ConditionContext.of(LocalVariables.of("is_met", () -> "true"))));
        assertFalse(instance.isMet(ConditionContext.of(LocalVariables.of("is_met", () -> "false"))));
    }

    @Test
    void valuesNeverLoseTheirAmpersands() {
        ConditionInstance instance = ConditionInstance.of(TestConditions.RESULT, "key", "a&b" + TestPlaceholders.echo("&c"));
        instance.isMet();
        assertEquals("a&b&c", TestConditions.lastCheck("a&b&c").values().getValue("key"));
        ConditionInstance.of(TestConditions.RESULT, "key", "a&b$$local").isMet(ConditionContext.of(LocalVariables.of("local", () -> "&d")));
        assertEquals("a&b&d", TestConditions.lastCheck("a&b&d").values().getValue("key"));
    }

    @Test
    void changesCreateNewInstancesWithTheSameIdentifier() {
        ConditionInstance instance = TestConditions.notMet();
        ConditionInstance changed = instance.withValue("result", "true");
        assertTrue(changed.isMet());
        assertFalse(instance.isMet());
        assertEquals(instance.getIdentifier(), changed.negate().withValues(Map.of()).getIdentifier());
        assertNull(changed.withValue("result", null).getValue("result"));
        assertTrue(instance.negate().isNegated());
        assertFalse(instance.isNegated());
        instance.getValues().params.put("result", "true");
        assertFalse(instance.isMet());
        assertEquals("own", instance.withIdentifier("own").getIdentifier());
    }

    /** Without the mod, nobody could tell conditions that don't exist on this side from the ones of missing mods. */
    @Test
    void knowsTheModOfConditionsThatDontExist() {
        ConditionInstance instance = TestConditions.unknown().withModId("missing_mod");
        assertEquals("missing_mod", instance.getModId());
        assertEquals("missing_mod", instance.withValue("a", "b").negate().duplicate().getModId());
        assertEquals(TestConditions.MOD_ID, TestConditions.met().withModId("missing_mod").getModId());
    }

    @Test
    void oldNamesWorkForReadingAndChangingValues() {
        ConditionInstance instance = TestConditions.notMet().withValue("old_result", "true");
        assertEquals(Map.of("result", "true"), instance.getValues().params);
        assertEquals("true", instance.getValue("old_result"));
        assertTrue(instance.withValue("old_result", null).getValues().params.isEmpty());
    }

    @Test
    void oldNamesAndIdentifiersGetUpdated() {
        ConditionInstance instance = ConditionInstance.of("persephone_test_old_result", "old_result", "true");
        assertTrue(instance.isMet());
        assertEquals("true", instance.getValue("result"));
        assertEquals(TestConditions.RESULT, instance.getConditionIdentifier());
        assertEquals(TestConditions.MOD_ID, instance.getModId());
    }

    // ---------------------------------------- Missing Conditions ----------------------------------------

    @Test
    void unknownConditionsGetSkippedAndKeepEverything() {
        ConditionInstance instance = new ConditionInstance("id", "persephone_test_missing", "missing_mod", Map.of("some", "value"), true);
        assertEquals(ConditionResult.SKIPPED, instance.check(ConditionContext.DEFAULT));
        assertTrue(instance.isMet());
        assertNull(instance.getCondition());
        assertEquals("persephone_test_missing", instance.getConditionIdentifier());
        assertEquals("missing_mod", instance.getModId());
        assertEquals("value", instance.getValue("some"));
        assertTrue(instance.duplicate().hasSameContent(instance));
        assertEquals(List.of(ConditionProblem.Type.UNKNOWN_CONDITION), instance.findProblems().stream().map(ConditionProblem::type).toList());
    }

    @Test
    void conditionsThatGetRegisteredLaterStartWorking() {
        ConditionInstance instance = ConditionInstance.of("persephone_test_registered_later", "old_name", "value");
        assertEquals(ConditionResult.SKIPPED, instance.check(ConditionContext.DEFAULT));
        ConditionRegistry.register(TestConditions.MOD_ID, SimpleCondition.builder("persephone_test_registered_later", Availability.EVERYWHERE, (values, context) -> "value".equals(values.getValue("name")))
                .parameter(Parameter.builder("name", ParameterType.TEXT).legacyNames("old_name").build()).build());
        assertEquals(ConditionResult.MET, instance.check(ConditionContext.DEFAULT));
    }

    /** Files that people write by hand mostly don't tell the mod, and servers don't have these conditions. */
    @Test
    void conditionsThatOnlyExistOnTheClientAreNeverMetWithoutThem() {
        ConditionInstance instance = ConditionInstance.of("persephone_test_not_on_servers");
        assertEquals(ConditionResult.SKIPPED, instance.check(ConditionContext.DEFAULT));
        ConditionRegistry.declareClientOnly(TestConditions.MOD_ID, List.of("persephone_test_not_on_servers"));
        assertEquals(ConditionResult.NOT_MET, instance.check(ConditionContext.DEFAULT));
        assertEquals(ConditionResult.NOT_MET, instance.negate().check(ConditionContext.DEFAULT));
        assertEquals(TestConditions.MOD_ID, instance.getModId());
    }

    // ---------------------------------------- Problems ----------------------------------------

    @Test
    void findsWrongValuesAndBrokenPlaceholders() {
        assertEquals(List.of(), problems("true"));
        assertEquals(List.of(ConditionProblem.Type.INVALID_PARAMETER), problems("maybe"));
        assertEquals(List.of(ConditionProblem.Type.PLACEHOLDER), problems("{\"placeholder\":\"persephone_test_does_not_exist\"}"));
        assertEquals(List.of(), problems(TestPlaceholders.echo("maybe")));
    }

    @Test
    void findsUnknownParameters() {
        ConditionProblem problem = ConditionInstance.of(TestConditions.RESULT, "result", "true", "key", "x", "resullt", "true").findProblems().getFirst();
        assertEquals(ConditionProblem.Type.UNKNOWN_PARAMETER, problem.type());
        assertEquals("resullt", problem.parameterName());
    }

    private static List<ConditionProblem.Type> problems(String result) {
        return ConditionInstance.of(TestConditions.RESULT, "result", result, "key", "x").findProblems().stream().map(ConditionProblem::type).toList();
    }

}
