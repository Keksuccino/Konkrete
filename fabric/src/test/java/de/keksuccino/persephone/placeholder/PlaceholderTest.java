package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Where placeholders get replaced, and their default texts and typed values.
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
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_main_thread", PlaceholderAvailability.EVERYWHERE, dps -> "replaced").mainThreadOnly());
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
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_client_only", PlaceholderAvailability.EVERYWHERE, dps -> "replaced").clientOnly());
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
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_failing_listener", PlaceholderAvailability.EVERYWHERE, dps -> "replaced").mainThreadOnly());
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
    void defaultsStandInTextsTheWayTheyGetParsed() {
        Placeholder placeholder = register(SimplePlaceholder.builder("placeholder_test_default", PlaceholderAvailability.EVERYWHERE, dps -> dps.getString("b", "") + dps.getString("a", "")).parameter("b", "say \"hi\" ").parameter("a", TestPlaceholders.echo("nested")));
        String text = placeholder.getDefaultPlaceholderString().toString();
        assertEquals("{\"placeholder\":\"placeholder_test_default\",\"params\":{\"b\":\"say \"hi\" \",\"a\":\"" + TestPlaceholders.echo("nested") + "\"}}", text);
        assertEquals("say \"hi\" nested", PlaceholderParser.replacePlaceholders(text));
        assertEquals("{\"placeholder\":\"x\"}", DeserializedPlaceholderString.build("x", null).toString());
    }

    @Test
    void newPlaceholdersInAnEditorGetValuesThatExistThere() {
        Identifier elements = Identifier.fromNamespaceAndPath("persephone_test", "placeholder_test_elements");
        ParameterLookups.register(elements, context -> (context.editor() instanceof List<?> ids) ? ids.stream().map(id -> ParameterLookup.Entry.of(context.parameter().getName() + "_" + id)).toList() : List.of());
        Placeholder placeholder = SimplePlaceholder.builder("placeholder_test_editor", PlaceholderAvailability.EVERYWHERE, dps -> "")
                .parameter(Parameter.builder("element", ParameterType.ELEMENT_ID).lookup(elements).build())
                .parameter(Parameter.builder("with_default", ParameterType.LOOKUP).lookup(elements).defaultValue("own").build())
                .parameter(Parameter.builder("always_empty", ParameterType.LOOKUP).lookup(elements).defaultValue("").build())
                .parameter(Parameter.builder("unknown_lookup", ParameterType.LOOKUP).lookup(Identifier.fromNamespaceAndPath("persephone_test", "placeholder_test_missing")).build())
                .parameter(Parameter.builder("for_code", ParameterType.TEXT).defaultValue("hidden").hidden().build())
                .build();
        String withoutElement = "{element=, with_default=own, always_empty=, unknown_lookup=}";

        assertEquals(withoutElement, placeholder.getDefaultPlaceholderString().params.toString());
        assertEquals("{element=element_first, with_default=own, always_empty=, unknown_lookup=}", placeholder.getDefaultPlaceholderString(List.of("first", "second")).params.toString());
        assertEquals(withoutElement, placeholder.getDefaultPlaceholderString(List.of()).params.toString());
        assertEquals(withoutElement, placeholder.getDefaultPlaceholderString(null).params.toString());
    }

    /**
     * The order of the calls must not matter, or an own name would sometimes get lost.
     */
    @Test
    void ownNamesWinOverLocalizationKeys() {
        SimplePlaceholder.Builder first = SimplePlaceholder.builder("placeholder_test_name", PlaceholderAvailability.EVERYWHERE, dps -> "").displayName(() -> "Name").description(() -> "Text").localizationKey("persephone_test.missing");
        SimplePlaceholder.Builder last = SimplePlaceholder.builder("placeholder_test_name", PlaceholderAvailability.EVERYWHERE, dps -> "").localizationKey("persephone_test.missing").displayName(() -> "Name").description(() -> "Text");
        for (SimplePlaceholder placeholder : new SimplePlaceholder[]{first.build(), last.build()}) {
            assertEquals("Name", placeholder.getDisplayName());
            assertEquals("Text", placeholder.getDescription());
        }
        SimplePlaceholder unnamed = SimplePlaceholder.builder("placeholder_test_name", PlaceholderAvailability.EVERYWHERE, dps -> "").localizationKey("persephone_test.missing").build();
        assertEquals("Placeholder Test Name", unnamed.getDisplayName());
        assertNull(unnamed.getDescription());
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
        PlaceholderRegistry.register("persephone_test", placeholder);
        return placeholder;
    }

}
