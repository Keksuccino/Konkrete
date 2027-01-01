package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registered test conditions. The registry is global and conditions can't get removed, so all of them get registered once per test JVM. Every test should use its own keys to stay isolated from other tests.
 */
final class TestConditions {

    static final String MOD_ID = "persephone_test";
    /** Is met if its parameter {@code result} is {@code true}. */
    static final String RESULT = id("persephone_test_result");
    private static final String FAILING = "persephone_test_failing_condition";
    static final String MAIN_THREAD_ONLY = id("persephone_test_main_thread_only");
    static final String CLIENT_ONLY = id("persephone_test_client_only");
    /** Waits while its parameter {@code loading} is {@code true}, and is met after that. */
    static final String LOADING = id("persephone_test_loading");

    private static final Map<String, AtomicInteger> CHECKS = new ConcurrentHashMap<>();
    private static final Map<String, List<Check>> RECORDED = new ConcurrentHashMap<>();

    static {
        register(SimpleCondition.builder(RESULT, Availability.EVERYWHERE, (values, context) -> {
            String key = values.getString("key", "");
            CHECKS.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
            RECORDED.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new Check(values, context));
            return values.getBoolean("result", false);
        }).parameter(Parameter.builder("result", ParameterType.BOOLEAN).defaultValue("false").legacyNames("old_result").build()).parameter("key", "").legacyIdentifiers("persephone_test_old_result"));
        register(SimpleCondition.builder(FAILING, Availability.EVERYWHERE, (values, context) -> {
            throw new IllegalStateException("Test condition failure");
        }));
        register(SimpleCondition.builder(MAIN_THREAD_ONLY, Availability.EVERYWHERE, (values, context) -> true).mainThreadOnly());
        register(SimpleCondition.builder(CLIENT_ONLY, Availability.EVERYWHERE, (values, context) -> true).clientOnly());
        register(SimpleCondition.builder(LOADING, Availability.EVERYWHERE, (values, context) -> true).loadingWhile((values, context) -> values.getBoolean("loading", false)).parameter("loading", "false"));
    }

    private TestConditions() {
    }

    /**
     * The compiler copies constants with a plain text into the classes that use them. Then this class never gets loaded there, so the conditions don't get registered.
     */
    @NotNull
    private static String id(@NotNull String id) {
        return id;
    }

    private static void register(@NotNull SimpleCondition.Builder condition) {
        ConditionRegistry.register(MOD_ID, condition.build());
    }

    @NotNull
    static ConditionInstance met() {
        return ConditionInstance.of(RESULT, "result", "true");
    }

    @NotNull
    static ConditionInstance notMet() {
        return ConditionInstance.of(RESULT, "result", "false");
    }

    /**
     * @param key Counts how often it gets checked, see {@link #checks(String)}.
     */
    @NotNull
    static ConditionInstance counting(@NotNull String key, boolean met) {
        return ConditionInstance.of(RESULT, "result", String.valueOf(met), "key", key);
    }

    /** Always throws an exception. */
    @NotNull
    static ConditionInstance failing() {
        return ConditionInstance.of(FAILING);
    }

    /** Belongs to a mod that isn't installed. */
    @NotNull
    static ConditionInstance unknown() {
        return ConditionInstance.of("persephone_test_unknown_condition");
    }

    static int checks(@NotNull String key) {
        AtomicInteger checks = CHECKS.get(key);
        return (checks != null) ? checks.get() : 0;
    }

    /** What the condition got in its last check. */
    @NotNull
    static Check lastCheck(@NotNull String key) {
        return RECORDED.get(key).getLast();
    }

    record Check(@NotNull ParameterValues values, @NotNull ConditionContext context) {
    }

}
