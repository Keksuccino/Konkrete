package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registered test placeholders for code that parses placeholders through the real {@link PlaceholderParser}.
 *
 * <p>The placeholder registry is global and placeholders can't get removed, so all of them get registered once per test JVM.
 * Value placeholders are keyed, so every test should use its own keys to stay isolated from other tests.</p>
 */
public final class TestPlaceholders {

    private static final String ECHO_IDENTIFIER = "persephone_test_echo";
    private static final String VALUE_IDENTIFIER = "persephone_test_value";
    private static final String JOIN_IDENTIFIER = "persephone_test_join";
    private static final String COUNTER_IDENTIFIER = "persephone_test_counter";
    private static final String PER_OCCURRENCE_COUNTER_IDENTIFIER = "persephone_test_per_occurrence_counter";
    private static final String NULL_IDENTIFIER = "persephone_test_null";
    private static final String FAILING_IDENTIFIER = "persephone_test_failing";
    private static final String CAPTURE_IDENTIFIER = "persephone_test_capture";
    private static final String MAIN_THREAD_VALUE_IDENTIFIER = "persephone_test_main_thread_value";
    private static final String NESTED_PARSE_IDENTIFIER = "persephone_test_nested_parse";
    private static final Map<String, String> VALUES = new ConcurrentHashMap<>();
    private static final Map<String, AtomicInteger> EVALUATIONS = new ConcurrentHashMap<>();
    private static final Map<String, AtomicInteger> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<String, DeserializedPlaceholderString> CAPTURED = new ConcurrentHashMap<>();

    static {
        register(SimplePlaceholder.builder(ECHO_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> dps.getValue("text")).parameter("text", ""));
        register(SimplePlaceholder.builder(VALUE_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> {
            count(EVALUATIONS, dps.getValue("key"));
            return VALUES.getOrDefault(dps.getValue("key"), "");
        }).parameter("key", ""));
        register(SimplePlaceholder.builder(JOIN_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> dps.getValue("first") + "|" + dps.getValue("second")).parameter("first", "").parameter("second", ""));
        register(SimplePlaceholder.builder(COUNTER_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> Integer.toString(count(COUNTERS, dps.getValue("key")))).parameter("key", ""));
        register(SimplePlaceholder.builder(PER_OCCURRENCE_COUNTER_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> Integer.toString(count(COUNTERS, dps.getValue("key")))).parameter("key", "").perOccurrence());
        register(SimplePlaceholder.builder(NULL_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> null).parameter("text", ""));
        register(SimplePlaceholder.builder(FAILING_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> {
            throw new IllegalStateException("Test placeholder failure");
        }).parameter("text", ""));
        register(SimplePlaceholder.builder(CAPTURE_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> {
            CAPTURED.put(dps.getValue("key"), dps);
            return "captured";
        }).parameter("key", "").parameter("text", ""));
        register(SimplePlaceholder.builder(MAIN_THREAD_VALUE_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> VALUES.getOrDefault(dps.getValue("key"), "")).parameter("key", "").mainThreadOnly());
        register(SimplePlaceholder.builder(NESTED_PARSE_IDENTIFIER, PlaceholderAvailability.EVERYWHERE, dps -> PlaceholderParser.replacePlaceholders(value(dps.getValue("key")))).parameter("key", ""));
    }

    private TestPlaceholders() {
    }

    private static void register(@NotNull SimplePlaceholder.Builder placeholder) {
        PlaceholderRegistry.register("persephone_test", placeholder.build());
    }

    private static int count(@NotNull Map<String, AtomicInteger> counters, @NotNull String key) {
        return counters.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
    }

    /**
     * Placeholders that only work in the main thread or on the client need this in tests, because there is no game that knows its main thread.
     *
     * @param thread Gets treated as the render thread of the client. NULL removes it, which has to happen after the test.
     */
    public static void setMainThread(@Nullable Thread thread) {
        MainThread.setSide((thread != null) ? new MainThread.Side(true, () -> Thread.currentThread() == thread) : null);
    }

    /** A placeholder that gets replaced with the given text. */
    @NotNull
    public static String echo(@NotNull String text) {
        return serialize(ECHO_IDENTIFIER, "text", text);
    }

    /** A placeholder with two values that gets replaced with both values joined by "|". A missing value gets joined as "null". */
    @NotNull
    public static String join(@NotNull String first, @NotNull String second) {
        return serialize(JOIN_IDENTIFIER, "first", first, "second", second);
    }

    @NotNull
    public static String echoIdentifier() {
        return ECHO_IDENTIFIER;
    }

    @NotNull
    public static String joinIdentifier() {
        return JOIN_IDENTIFIER;
    }

    /** A placeholder that gets replaced with the current value of the given key, see {@link #setValue(String, String)}. */
    @NotNull
    public static String value(@NotNull String key) {
        return serialize(VALUE_IDENTIFIER, "key", key);
    }

    public static void setValue(@NotNull String key, @NotNull String value) {
        VALUES.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
    }

    /** How often the value placeholder of the given key got evaluated. */
    public static int evaluations(@NotNull String key) {
        AtomicInteger evaluations = EVALUATIONS.get(key);
        return (evaluations != null) ? evaluations.get() : 0;
    }

    /**
     * A placeholder that gets replaced with how often a counter placeholder of the given key got replaced, so every call returns a new number.
     * It does not get evaluated per occurrence, like most placeholders.
     */
    @NotNull
    public static String counter(@NotNull String key) {
        return serialize(COUNTER_IDENTIFIER, "key", key);
    }

    /** Like {@link #counter(String)} and sharing its counters, but evaluated per occurrence, see {@link Placeholder#isEvaluatedPerOccurrence(DeserializedPlaceholderString)}. */
    @NotNull
    public static String perOccurrenceCounter(@NotNull String key) {
        return serialize(PER_OCCURRENCE_COUNTER_IDENTIFIER, "key", key);
    }

    /** A placeholder that returns null as replacement. */
    @NotNull
    public static String nullReplacement(@NotNull String text) {
        return serialize(NULL_IDENTIFIER, "text", text);
    }

    /** A placeholder that throws an exception when it gets replaced. */
    @NotNull
    public static String failing(@NotNull String text) {
        return serialize(FAILING_IDENTIFIER, "text", text);
    }

    /** A placeholder that remembers what it got called with under the given key (see {@link #captured(String)}) and gets replaced with "captured". */
    @NotNull
    public static String capture(@NotNull String key, @NotNull String text) {
        return serialize(CAPTURE_IDENTIFIER, "key", key, "text", text);
    }

    /** What the capture placeholder of the given key got called with the last time, or null if it never got called. */
    @Nullable
    public static DeserializedPlaceholderString captured(@NotNull String key) {
        return CAPTURED.get(key);
    }

    /** Like {@link #value(String)}, but it only gets replaced in the thread set with {@link #setMainThread(Thread)}. */
    @NotNull
    public static String mainThreadValue(@NotNull String key) {
        return serialize(MAIN_THREAD_VALUE_IDENTIFIER, "key", key);
    }

    /**
     * A placeholder that parses the value placeholder of the given key (see {@link #value(String)}) itself through {@link PlaceholderParser}
     * while it gets replaced, and gets replaced with the result of that parse.
     */
    @NotNull
    public static String nestedParse(@NotNull String key) {
        return serialize(NESTED_PARSE_IDENTIFIER, "key", key);
    }

    @NotNull
    private static String serialize(@NotNull String identifier, @NotNull String... namesAndValues) {
        return DeserializedPlaceholderString.of(identifier, namesAndValues).toString();
    }

}
