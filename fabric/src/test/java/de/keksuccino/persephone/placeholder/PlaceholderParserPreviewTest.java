package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.capture;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.value;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Previews replace everything that works right now, and never ask placeholders that don't. The placeholders of {@link TestPlaceholders} work everywhere.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserPreviewTest {

    private static final AtomicInteger EVALUATIONS = new AtomicInteger();
    private static final Placeholder WORLD = create("preview_test_world", PlaceholderAvailability.WORLD);
    private static final Placeholder LOADING = create("preview_test_loading", PlaceholderAvailability.GAME_LOADING, PlaceholderAvailability.WORLD_LOADING);
    private static final Placeholder OTHER = create("preview_test_other", PlaceholderAvailability.OTHER);

    @NotNull
    private static Placeholder create(@NotNull String identifier, @NotNull PlaceholderAvailability... availability) {
        return SimplePlaceholder.builder(identifier, List.of(availability), dps -> {
            EVALUATIONS.incrementAndGet();
            return "<" + dps.getValue("text") + ">";
        }).parameter("text", "").build();
    }

    @NotNull
    private static String text(@NotNull Placeholder placeholder, @NotNull String value) {
        return DeserializedPlaceholderString.of(placeholder.getIdentifier(), "text", value).toString();
    }

    @BeforeAll
    static void registerPlaceholders() {
        for (Placeholder placeholder : List.of(WORLD, LOADING, OTHER)) PlaceholderRegistry.register("persephone_test", placeholder);
    }

    @BeforeEach
    void leaveAllPlaces() {
        setPlaces();
        EVALUATIONS.set(0);
    }

    @AfterEach
    void restoreGlobalState() {
        PlaceholderAvailability.setCurrentCheck(null);
    }

    private static void setPlaces(@NotNull PlaceholderAvailability... places) {
        PlaceholderAvailability.setCurrentCheck(Set.of(places)::contains);
    }

    private static void assertStaysRaw(@NotNull String text, @NotNull Placeholder... unavailable) {
        PlaceholderPreview preview = PlaceholderParser.preview(text);
        assertEquals(text, preview.text());
        assertEquals(List.of(unavailable), preview.unavailable());
        assertFalse(preview.isComplete());
    }

    @Test
    void textsLookLikeNormalOnesIfEverythingWorks() {
        assertEquals(new PlaceholderPreview("", List.of()), PlaceholderParser.preview(null));
        PlaceholderPreview preview = PlaceholderParser.preview("&a" + join(echo("x"), "y") + " {\"placeholder\":\"preview_test_unknown\"}");
        assertEquals("§ax|y {\"placeholder\":\"preview_test_unknown\"}", preview.text());
        assertTrue(preview.isComplete());
        assertEquals(PlaceholderParser.getTextTooLongMessage(), PlaceholderParser.preview("x".repeat(PlaceholderParser.MAX_TEXT_LENGTH + 1)).text());
    }

    @Test
    void unavailablePlaceholdersStayAndGetReportedOnce() {
        String first = text(WORLD, "1");
        String second = text(WORLD, "2");
        PlaceholderPreview preview = PlaceholderParser.preview(first + echo(" a ") + second + echo(" b ") + first + text(LOADING, ""));
        assertEquals(first + " a " + second + " b " + first + text(LOADING, ""), preview.text());
        assertEquals(List.of(WORLD, LOADING), preview.unavailable());
        assertEquals(0, EVALUATIONS.get());
    }

    @Test
    void placeholdersWithUnavailableOnesInTheirParametersDontGetReplacedEither() {
        assertStaysRaw(join(echo("a"), echo(text(WORLD, "1"))), WORLD);
        assertStaysRaw(capture("preview_outer", "a " + text(WORLD, "1")), WORLD);
        assertNull(TestPlaceholders.captured("preview_outer"));
        // Without the inner placeholders, the parameters of unavailable ones don't matter
        assertStaysRaw(text(WORLD, capture("preview_inner", text(LOADING, "1"))), WORLD);
        assertNull(TestPlaceholders.captured("preview_inner"));
        assertEquals(0, EVALUATIONS.get());
    }

    @Test
    void unavailablePlaceholdersThatOthersReturnStayToo() {
        TestPlaceholders.setValue("preview_returned", "in " + text(WORLD, "1"));
        PlaceholderPreview preview = PlaceholderParser.preview("a " + value("preview_returned"));
        assertEquals("a in " + text(WORLD, "1"), preview.text());
        assertEquals(List.of(WORLD), preview.unavailable());
        assertStaysRaw(capture("preview_returned_in_value", value("preview_returned")), WORLD);
        assertNull(TestPlaceholders.captured("preview_returned_in_value"));
        assertEquals(0, EVALUATIONS.get());
    }

    @Test
    void unavailablePlaceholdersHaveTheOrderOfTheText() {
        String world = text(WORLD, "1");
        String loading = text(LOADING, "1");
        String other = text(OTHER, "1");
        assertStaysRaw(join(world, loading), WORLD, LOADING);
        assertStaysRaw(join(loading, world), LOADING, WORLD);
        assertStaysRaw(join(echo(other) + loading, join(loading, world)) + other, OTHER, LOADING, WORLD);
        assertStaysRaw(world + join(loading, world + other), WORLD, LOADING, OTHER);
        // The one that another placeholder returns gets found last
        TestPlaceholders.setValue("preview_order", loading);
        assertEquals(List.of(WORLD, LOADING, OTHER), PlaceholderParser.preview(world + value("preview_order") + other).unavailable());
        assertStaysRaw(join(world, value("preview_order")) + other, WORLD, LOADING, OTHER);
    }

    @Test
    void placeholdersGetReplacedInOneOfTheirPlaces() {
        setPlaces(PlaceholderAvailability.WORLD_LOADING);
        assertEquals(new PlaceholderPreview("<1>", List.of()), PlaceholderParser.preview(text(LOADING, "1")));
        assertStaysRaw(text(WORLD, "1"), WORLD);
        setPlaces(PlaceholderAvailability.WORLD);
        assertEquals(new PlaceholderPreview("<<1>>", List.of()), PlaceholderParser.preview(text(WORLD, text(WORLD, "1"))));
        // Nobody knows if this place is there right now
        setPlaces(PlaceholderAvailability.values());
        assertStaysRaw(text(OTHER, "1"), OTHER);
    }

    @Test
    void normalTextsReplaceUnavailablePlaceholdersToo() {
        assertEquals("<1>|<2>", PlaceholderParser.replacePlaceholders(join(text(WORLD, "1"), text(OTHER, "2"))));
    }

    @Test
    void previewsAndNormalTextsDontShareIncompleteResults() {
        TestPlaceholderCaching.on();
        String inner = "a " + text(WORLD, "1");
        String text = "cached " + capture("preview_cached", inner) + echo(inner);

        assertStaysRaw(text, WORLD);
        assertEquals("cached captureda <1>", PlaceholderParser.replacePlaceholders(text));
        assertNotNull(TestPlaceholders.captured("preview_cached"));
        assertEquals("a <1>", TestPlaceholders.captured("preview_cached").params.get("text"));
        assertEquals("a <1>", PlaceholderParser.replacePlaceholders(inner));
        // The results of the normal texts are cached now
        int evaluations = EVALUATIONS.get();
        assertStaysRaw(text, WORLD);
        assertStaysRaw(inner, WORLD);
        assertEquals("cached captureda <1>", PlaceholderParser.replacePlaceholders(text));
        assertEquals(evaluations, EVALUATIONS.get());
    }

    @Test
    void previewsNeverShowOldValues() {
        TestPlaceholderCaching.on();
        String text = echo("now " + value("preview_old"));
        TestPlaceholders.setValue("preview_old", "1");
        assertEquals("now 1", PlaceholderParser.replacePlaceholders(text));
        TestPlaceholders.setValue("preview_old", "2");
        assertEquals("now 2", PlaceholderParser.preview(text).text());
    }

    @Test
    void clientPlaceholdersAreNeverAvailableOnDedicatedServers() {
        Placeholder clientOnly = SimplePlaceholder.builder("preview_test_client", PlaceholderAvailability.EVERYWHERE, dps -> "client").clientOnly().build();
        PlaceholderRegistry.register("persephone_test", clientOnly);
        AtomicInteger skips = new AtomicInteger();
        Consumer<Placeholder> listener = ignored -> skips.incrementAndGet();
        PlaceholderParser.addSkipListener(listener);
        PlaceholderAvailability.setCurrentCheck(null);
        MainThread.setSide(new MainThread.Side(false, () -> true));
        try {
            assertStaysRaw("{\"placeholder\":\"preview_test_client\"}", clientOnly);
            // Only real texts report it
            assertEquals(0, skips.get());
        } finally {
            MainThread.setSide(null);
            PlaceholderParser.removeSkipListener(listener);
        }
    }

    @Test
    void dedicatedServersAlwaysHaveAWorld() {
        PlaceholderAvailability.setCurrentCheck(null);
        MainThread.setSide(new MainThread.Side(false, () -> true));
        try {
            Set<PlaceholderAvailability> current = Set.of(PlaceholderAvailability.EVERYWHERE, PlaceholderAvailability.WORLD, PlaceholderAvailability.WORLD_MULTIPLAYER);
            for (PlaceholderAvailability place : PlaceholderAvailability.values()) assertEquals(current.contains(place), place.isCurrent(), place.name());
            assertTrue(WORLD.isAvailable());
            assertFalse(LOADING.isAvailable());
        } finally {
            MainThread.setSide(null);
        }
    }

}
