package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.threading.MainThread;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GeneralConditionsTest {

    @BeforeAll
    static void registerConditions() {
        BuiltInConditions.register();
    }

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    // ---------------------------------------- Comparing ----------------------------------------

    @ParameterizedTest
    @CsvSource({
            "equals, some text, some text, true",
            "equals, some text, Some Text, false",
            "equals, '', '', true",
            "contains, some text, me te, true",
            "contains, some text, other, false",
            "starts_with, some text, some, true",
            "starts_with, some text, text, false",
            "starts-with, some text, some, true",
            "ends_with, some text, text, true",
            "ends_with, some text, some, false",
            "ENDS-WITH, some text, text, true",
            "equals, §aGreen §LBold, &aGreen &lBold, true",
            "something, some text, some text, false"
    })
    void comparesTexts(String mode, String text, String compareWith, boolean met) {
        assertEquals(met, ConditionInstance.of("is_text", "mode", mode, "text", text, "compare_with", compareWith).isMet());
    }

    @ParameterizedTest
    @CsvSource({
            "equals, 5, 5.0, true",
            "equals, 5, 5.01, false",
            "bigger_than, 5.5, 5, true",
            "bigger_than, 5, 5, false",
            "bigger-than, 6, 5, true",
            "smaller_than, -6, -5, true",
            "smaller_than, 5, 5, false",
            "bigger_than_or_equals, 5, 5, true",
            "bigger_than_or_equals, 4, 5, false",
            "smaller_than_or_equals, 5, 5, true",
            "smaller-than-or-equals, 6, 5, false",
            "equals, ' 5 ', 5, true",
            "equals, 10, text, false",
            "smaller_than, text, 20, false",
            "equals, '', 10, false",
            "equals, NaN, NaN, false",
            "something, 10, 10, false"
    })
    void comparesNumbers(String mode, String number, String compareWith, boolean met) {
        assertEquals(met, ConditionInstance.of("is_number", "mode", mode, "number", number, "compare_with", compareWith).isMet());
    }

    @Test
    void missingValuesUseTheDefaultOnes() {
        assertTrue(ConditionInstance.of("is_text").isMet());
        assertTrue(ConditionInstance.of("is_number").isMet());
        assertTrue(ConditionInstance.of("is_number", "mode", "smaller_than", "number", "1").isMet());
    }

    // ---------------------------------------- Once per Session ----------------------------------------

    @Test
    void everyInstanceIsOnlyMetOnce() {
        ConditionInstance instance = ConditionInstance.of("once_per_session");
        assertTrue(instance.hasSideEffects());
        assertTrue(instance.isMet());
        assertFalse(instance.isMet());
        assertFalse(ConditionInstance.of("once_per_session").withIdentifier(instance.getIdentifier()).isMet());
        assertTrue(instance.duplicate().isMet());
        ConditionInstance negated = ConditionInstance.of("once_per_session").negate();
        assertFalse(negated.isMet());
        assertTrue(negated.isMet());
    }

    @Test
    void instancesAreMetAgainAfterAReset() {
        ConditionInstance instance = ConditionInstance.of("once_per_session");
        instance.isMet();
        Conditions.resetOncePerSession();
        assertTrue(instance.isMet());
        assertFalse(instance.isMet());
    }

    @Test
    void oncePerSessionNeedsAnInstance() {
        assertFalse(ConditionRegistry.getCondition("once_per_session").isMet(new ParameterValues(), ConditionContext.DEFAULT));
    }

    @Test
    void onlyOneThreadMeetsAnInstance() throws InterruptedException {
        int threads = 8;
        int instances = 200;
        AtomicInteger met = new AtomicInteger();
        ConditionInstance[] shared = new ConditionInstance[instances];
        for (int i = 0; i < instances; i++) shared[i] = ConditionInstance.of("once_per_session");
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                executor.submit(() -> {
                    start.await();
                    for (ConditionInstance instance : shared) {
                        if (instance.isMet()) met.incrementAndGet();
                    }
                    return null;
                });
            }
            start.countDown();
        }
        assertEquals(instances, met.get());
    }

    // ---------------------------------------- Game ----------------------------------------

    @ParameterizedTest
    @CsvSource({
            "first, true",
            "'first, Second', true",
            "'first, missing', false",
            "'missing, first', false",
            "'', false",
            "' , ', false"
    })
    void allModsHaveToBeLoaded(String mods, boolean met) {
        assertEquals(met, GeneralConditions.areModsLoaded(new ParameterValues(Map.of("mods", mods)), Set.of("first", "second")::contains));
    }

    @Test
    void serversHaveNoLanguage() {
        MainThread.setSide(new MainThread.Side(false, () -> true));
        assertFalse(ConditionInstance.of("is_language").isMet());
        MainThread.setSide(new MainThread.Side(true, () -> true));
        // Would fail if it asked the client, because there is none
        assertFalse(ConditionInstance.of("is_language").isMet(ConditionContext.builder().level(TestInstances.allocate(ServerLevel.class)).build()));
    }

}
