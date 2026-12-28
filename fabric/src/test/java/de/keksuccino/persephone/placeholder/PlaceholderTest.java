package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Where placeholders get replaced, and the examples and typed values of placeholders.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderTest {

    private final List<Placeholder> skipped = new ArrayList<>();
    private final Consumer<Placeholder> skipListener = this.skipped::add;

    @AfterEach
    void restoreGlobalState() {
        PlaceholderParser.removeSkipListener(this.skipListener);
        MainThread.setSide(null);
    }

    @Test
    void mainThreadOnlyPlaceholderGetsSkippedAndReportedOnceInOtherThreads() {
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_main_thread", dps -> "replaced").mainThreadOnly());
        String text = placeholder.getDefaultPlaceholderString().toString();
        PlaceholderParser.addSkipListener(this.skipListener);

        MainThread.setSide(new MainThread.Side(true, () -> false));
        assertEquals(text + " x", PlaceholderParser.replacePlaceholders(text + " x"));
        assertEquals(text, PlaceholderParser.findPlaceholders(text).get(0).getReplacement());
        assertEquals(List.of(placeholder), this.skipped);

        MainThread.setSide(new MainThread.Side(true, () -> true));
        assertEquals("replaced x", PlaceholderParser.replacePlaceholders(text + " x"));
        assertEquals("replaced", PlaceholderParser.findPlaceholders(text).get(0).getReplacement());
    }

    @Test
    void clientOnlyPlaceholderGetsSkippedOnDedicatedServers() {
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_client_only", dps -> "replaced").clientOnly());
        String text = placeholder.getDefaultPlaceholderString().toString();
        PlaceholderParser.addSkipListener(this.skipListener);

        MainThread.setSide(new MainThread.Side(false, () -> true));
        assertEquals(text, PlaceholderParser.replacePlaceholders(text));
        assertEquals(List.of(PlaceholderProblem.Type.CLIENT_ONLY), PlaceholderParser.findProblems(text).stream().map(PlaceholderProblem::type).toList());
        assertEquals(List.of(placeholder), this.skipped);

        MainThread.setSide(new MainThread.Side(true, () -> false));
        assertEquals("replaced", PlaceholderParser.replacePlaceholders(text));
        assertTrue(PlaceholderParser.findProblems(text).isEmpty());
    }

    @Test
    void failingSkipListenerDoesNotBreakTheText() {
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_failing_listener", dps -> "replaced").mainThreadOnly());
        String text = placeholder.getDefaultPlaceholderString().toString();
        MainThread.setSide(new MainThread.Side(true, () -> false));
        Consumer<Placeholder> failing = ignored -> {
            throw new IllegalStateException("Test listener failure");
        };
        PlaceholderParser.addSkipListener(failing);
        try {
            assertEquals(text + " x", PlaceholderParser.replacePlaceholders(text + " " + TestPlaceholders.echo("x")));
        } finally {
            PlaceholderParser.removeSkipListener(failing);
        }
    }

    @Test
    void examplesStandInTextsTheWayTheyGetParsed() {
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_example", dps -> dps.getString("b", "") + dps.getString("a", "")).value("b", "say \"hi\" ").value("a", TestPlaceholders.echo("nested")));
        String example = placeholder.getDefaultPlaceholderString().toString();
        assertEquals("{\"placeholder\":\"placeholder_test_example\",\"values\":{\"b\":\"say \"hi\" \",\"a\":\"" + TestPlaceholders.echo("nested") + "\"}}", example);
        assertEquals("say \"hi\" nested", PlaceholderParser.replacePlaceholders(example));
        assertEquals("{\"placeholder\":\"x\"}", DeserializedPlaceholderString.build("x", null).toString());
    }

    @Test
    void typedValuesUseTheFallbackIfTheyAreMissingOrInvalid() {
        DeserializedPlaceholderString dps = DeserializedPlaceholderString.of("x", "int", " 1 000", "decimal", "2.5", "bool", " TRUE ", "text", "abc", "nan", "NaN");
        assertEquals(1000, dps.getInt("int", -1));
        assertEquals(1000L, dps.getLong("int", -1L));
        assertEquals(-1, dps.getInt("decimal", -1));
        assertEquals(2.5F, dps.getFloat("decimal", -1.0F));
        assertEquals(2.5D, dps.getDouble("decimal", -1.0D));
        assertEquals(-1.0D, dps.getDouble("nan", -1.0D));
        assertEquals(-1L, dps.getLong("text", -1L));
        assertEquals(-1, dps.getInt("missing", -1));
        assertTrue(dps.getBoolean("bool", false));
        assertTrue(dps.getBoolean("text", true));
        assertFalse(dps.getBoolean("missing", false));
        assertEquals("abc", dps.getString("text", "fallback"));
        assertEquals("fallback", dps.getString("missing", "fallback"));
    }

    @NotNull
    private static Placeholder register(@NotNull SimplePlaceholder.Builder builder) {
        Placeholder placeholder = builder.build();
        PlaceholderRegistry.register(placeholder);
        return placeholder;
    }

}
