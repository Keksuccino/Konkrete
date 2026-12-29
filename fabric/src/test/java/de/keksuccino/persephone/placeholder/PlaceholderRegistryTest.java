package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The registry is global and has no removal API, so every test registers placeholders with its own identifiers.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderRegistryTest {

    @Test
    void missingIdentifierFindsNothing() {
        assertNull(PlaceholderRegistry.getPlaceholder(null));
        ParsedPlaceholder parsed = PlaceholderParser.findPlaceholders("{\"placeholder\":\"\"}").get(0);
        assertNull(parsed.getIdentifier());
        assertNull(parsed.getPlaceholder());
        assertNull(parsed.getParameters());
        assertEquals("{\"placeholder\":\"\"}", parsed.getReplacement());
    }

    @Test
    void mainIdentifierIsFoundDirectly() {
        TestPlaceholder placeholder = new TestPlaceholder("registry_test_main", null, null);
        PlaceholderRegistry.register("persephone_test", placeholder);
        assertSame(placeholder, PlaceholderRegistry.getPlaceholder("registry_test_main"));
        assertNull(PlaceholderRegistry.getPlaceholder("registry_test_main_unknown"));
    }

    @Test
    void legacyIdentifierFindsItsPlaceholder() {
        TestPlaceholder placeholder = new TestPlaceholder("registry_test_legacy", List.of("registry_test_legacy_a", "registry_test_legacy_b"), null);
        PlaceholderRegistry.register("persephone_test", placeholder);
        assertSame(placeholder, PlaceholderRegistry.getPlaceholder("registry_test_legacy_a"));
        assertSame(placeholder, PlaceholderRegistry.getPlaceholder("registry_test_legacy_b"));
    }

    @Test
    void mainIdentifierWinsOverLegacyIdentifierOfEarlierPlaceholder() {
        TestPlaceholder withLegacy = new TestPlaceholder("registry_test_early_legacy_owner", List.of("registry_test_contested_late_main"), null);
        TestPlaceholder withMain = new TestPlaceholder("registry_test_contested_late_main", null, null);
        PlaceholderRegistry.register("persephone_test", withLegacy);
        assertSame(withLegacy, PlaceholderRegistry.getPlaceholder("registry_test_contested_late_main"));
        PlaceholderRegistry.register("persephone_test", withMain);
        assertSame(withMain, PlaceholderRegistry.getPlaceholder("registry_test_contested_late_main"));
        assertSame(withLegacy, PlaceholderRegistry.getPlaceholder("registry_test_early_legacy_owner"));
    }

    @Test
    void mainIdentifierWinsOverLegacyIdentifierOfLaterPlaceholder() {
        TestPlaceholder withMain = new TestPlaceholder("registry_test_contested_early_main", null, null);
        TestPlaceholder withLegacy = new TestPlaceholder("registry_test_late_legacy_owner", List.of("registry_test_contested_early_main"), null);
        PlaceholderRegistry.register("persephone_test", withMain);
        PlaceholderRegistry.register("persephone_test", withLegacy);
        assertSame(withMain, PlaceholderRegistry.getPlaceholder("registry_test_contested_early_main"));
    }

    @Test
    void firstRegisteredLegacyIdentifierWins() {
        TestPlaceholder first = new TestPlaceholder("registry_test_first_legacy_owner", List.of("registry_test_shared_legacy"), null);
        TestPlaceholder second = new TestPlaceholder("registry_test_second_legacy_owner", List.of("registry_test_shared_legacy"), null);
        PlaceholderRegistry.register("persephone_test", first);
        PlaceholderRegistry.register("persephone_test", second);
        assertSame(first, PlaceholderRegistry.getPlaceholder("registry_test_shared_legacy"));
    }

    @Test
    void duplicateMainIdentifierIsRejectedAndKeepsTheFirstPlaceholder() {
        TestPlaceholder first = new TestPlaceholder("registry_test_duplicate", null, null);
        PlaceholderRegistry.register("persephone_test", first);
        long revision = PlaceholderRegistry.getRevision();
        assertThrows(IllegalStateException.class, () -> PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_duplicate", null, null)));
        assertSame(first, PlaceholderRegistry.getPlaceholder("registry_test_duplicate"));
        assertEquals(revision, PlaceholderRegistry.getRevision());
    }

    @Test
    void registrationKeepsTheOrderAndCallsOnRegistered() {
        TestPlaceholder first = new TestPlaceholder("registry_test_order_first", null, null);
        TestPlaceholder second = new TestPlaceholder("registry_test_order_second", null, null);
        PlaceholderRegistry.register("persephone_test", first);
        PlaceholderRegistry.register("persephone_test", second);
        List<Placeholder> placeholders = PlaceholderRegistry.getPlaceholders();
        assertTrue(placeholders.indexOf(first) < placeholders.indexOf(second));
        assertEquals(1, first.registrations.get());
        assertEquals(1, second.registrations.get());
        placeholders.clear();
        assertTrue(PlaceholderRegistry.getPlaceholders().contains(first));
    }

    @Test
    void revisionIncreasesWithEveryRegistration() {
        long before = PlaceholderRegistry.getRevision();
        PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_revision_a", null, null));
        long afterFirst = PlaceholderRegistry.getRevision();
        PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_revision_b", List.of("registry_test_revision_b_legacy"), null));
        long afterSecond = PlaceholderRegistry.getRevision();
        assertTrue(afterFirst > before);
        assertTrue(afterSecond > afterFirst);
    }

    @Test
    void parametersGetReadOnceWhenThePlaceholderGetsRegistered() {
        AtomicInteger parameterCalls = new AtomicInteger();
        TestPlaceholder placeholder = new TestPlaceholder("registry_test_parameters", null, () -> {
            parameterCalls.incrementAndGet();
            return new ArrayList<>(parameters("first", "second"));
        });
        PlaceholderRegistry.register("persephone_test", placeholder);
        assertEquals(1, parameterCalls.get());
        String text = "{\"placeholder\":\"registry_test_parameters\",\"params\":{\"first\":\"a\",\"second\":\"b\"}}";
        for (int i = 0; i < 3; i++) assertEquals("a|b", PlaceholderParser.replacePlaceholders(text));
        assertEquals(2, PlaceholderParser.findPlaceholders(text).get(0).getParameters().size());
        assertEquals(1, parameterCalls.get());
        assertEquals(List.of("first", "second"), PlaceholderRegistry.getParameters(placeholder).getNames());
    }

    @Test
    void registrationRemembersTheMod() {
        TestPlaceholder placeholder = new TestPlaceholder("registry_test_mod", List.of("registry_test_mod_legacy"), null);
        PlaceholderRegistry.register("some_mod", placeholder);
        assertEquals("some_mod", PlaceholderRegistry.getRegistration("registry_test_mod").modId());
        assertSame(placeholder, PlaceholderRegistry.getRegistration("registry_test_mod_legacy").entry());
        assertNull(PlaceholderRegistry.getRegistration("registry_test_mod_unknown"));
    }

    @Test
    void invalidPlaceholdersDontGetRegistered() {
        long revision = PlaceholderRegistry.getRevision();
        for (String identifier : new String[]{"", "Registry_test", "registry test", "registry:test", "registry_t\u00E4st", "registry\"test"}) {
            assertThrows(IllegalArgumentException.class, () -> PlaceholderRegistry.register("persephone_test", new TestPlaceholder(identifier, null, null)), identifier);
        }
        for (String legacyIdentifier : new String[]{"", "registry\"test"}) {
            assertThrows(IllegalArgumentException.class, () -> PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_invalid", List.of(legacyIdentifier), null)), legacyIdentifier);
        }
        assertThrows(IllegalArgumentException.class, () -> PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_invalid", null, () -> parameters("same", "same"))));
        assertThrows(IllegalArgumentException.class, () -> PlaceholderRegistry.register("persephone_test", SimplePlaceholder.builder("registry_test_invalid", List.<PlaceholderAvailability>of(), dps -> "").build()));
        assertNull(PlaceholderRegistry.getPlaceholder("registry_test_invalid"));
        assertEquals(revision, PlaceholderRegistry.getRevision());
        // Old identifiers can have all other characters
        PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test-valid_1", List.of("Registry Test: Valid!"), null));
        assertEquals("null|null", PlaceholderParser.replacePlaceholders("{\"placeholder\":\"Registry Test: Valid!\"}"));
    }

    @Test
    void categoriesAreSortedByNameWithTheOtherOnesAtTheEnd() {
        Object editor = new Object();
        Category first = Category.register("registry_test_category_a", "registry_test.category_a", "icon");
        Category second = Category.register("registry_test_category_b", "registry_test.category_b", "icon");
        Category hidden = Category.register("registry_test_category_hidden", "registry_test.category_hidden", "icon");
        // Upper case letters come before lower case ones without a real name order
        register("registry_test_category_1", "b name", second, editor);
        register("registry_test_category_2", "A name", second, editor);
        register("registry_test_category_4", "same name", first, editor);
        register("registry_test_category_3", "same name", first, editor);
        register("registry_test_category_5", "with other category", Category.OTHER, editor);
        register("registry_test_category_6", "hidden", hidden, new Object());

        Map<Category, List<Placeholder>> categories = PlaceholderRegistry.getPlaceholdersByCategory(editor);
        List<Category> order = new ArrayList<>(categories.keySet());
        assertEquals(Category.OTHER, order.getLast());
        assertTrue(order.contains(first) && (order.indexOf(first) < order.indexOf(second)));
        assertFalse(order.contains(hidden));
        assertEquals(List.of("registry_test_category_2", "registry_test_category_1"), identifiers(categories.get(second)));
        assertEquals(List.of("registry_test_category_3", "registry_test_category_4"), identifiers(categories.get(first)));
        assertTrue(identifiers(categories.get(Category.OTHER)).contains("registry_test_category_5"));
    }

    /**
     * @param editor The only editor whose list shows the placeholder.
     */
    private static void register(@NotNull String identifier, @NotNull String displayName, @NotNull Category category, @NotNull Object editor) {
        PlaceholderRegistry.register("persephone_test", new TestPlaceholder(identifier, null, null) {

            @Override
            public @NotNull String getDisplayName() {
                return displayName;
            }

            @Override
            public @NotNull Category getCategory() {
                return category;
            }

            @Override
            public boolean isShownIn(@Nullable Object currentEditor) {
                return currentEditor == editor;
            }

        });
    }

    @NotNull
    private static List<String> identifiers(@NotNull List<Placeholder> placeholders) {
        return placeholders.stream().map(Placeholder::getIdentifier).toList();
    }

    @NotNull
    private static List<Parameter> parameters(@NotNull String... names) {
        return Arrays.stream(names).map(name -> Parameter.builder(name, ParameterType.TEXT).build()).toList();
    }

    @Test
    void parametersOfUnregisteredPlaceholderComeFromThePlaceholder() {
        assertEquals(List.of("text"), PlaceholderRegistry.getParameters(new TestPlaceholder("registry_test_unregistered", null, () -> parameters("text"))).getNames());
        assertTrue(PlaceholderRegistry.getParameters(new TestPlaceholder("registry_test_unregistered_without_parameters", null, null)).isEmpty());
    }

    @Test
    void placeholderWithSameIdentifierAsRegisteredOneDoesNotGetItsParameters() {
        PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_same_identifier", null, () -> parameters("registered")));
        TestPlaceholder other = new TestPlaceholder("registry_test_same_identifier", null, () -> parameters("other"));
        assertEquals(List.of("other"), PlaceholderRegistry.getParameters(other).getNames());
    }

    @Test
    void concurrentRegistrationsAreAllVisible() throws Exception {
        int threads = 8;
        int perThread = 25;
        long before = PlaceholderRegistry.getRevision();
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int thread = 0; thread < threads; thread++) {
                int threadIndex = thread;
                futures.add(executor.submit(() -> {
                    await(start);
                    for (int i = 0; i < perThread; i++) {
                        PlaceholderRegistry.register("persephone_test", new TestPlaceholder("registry_test_concurrent_" + threadIndex + "_" + i, List.of("registry_test_concurrent_legacy_" + threadIndex + "_" + i), null));
                    }
                }));
            }
            start.countDown();
            for (Future<?> future : futures) future.get(10L, TimeUnit.SECONDS);
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5L, TimeUnit.SECONDS));
        }
        assertEquals(before + (threads * perThread), PlaceholderRegistry.getRevision());
        Set<String> registered = PlaceholderRegistry.getPlaceholders().stream().map(Placeholder::getIdentifier).collect(Collectors.toSet());
        for (int thread = 0; thread < threads; thread++) {
            for (int i = 0; i < perThread; i++) {
                String identifier = "registry_test_concurrent_" + thread + "_" + i;
                assertTrue(registered.contains(identifier));
                Placeholder placeholder = PlaceholderRegistry.getPlaceholder(identifier);
                assertSame(placeholder, PlaceholderRegistry.getPlaceholder("registry_test_concurrent_legacy_" + thread + "_" + i));
            }
        }
    }

    private static void await(@NotNull CountDownLatch latch) {
        try {
            if (!latch.await(5L, TimeUnit.SECONDS)) throw new AssertionError("Timed out waiting for the start signal");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }

    private static class TestPlaceholder extends Placeholder {

        private final List<String> legacyIdentifiers;
        private final Supplier<List<Parameter>> parameters;
        private final AtomicInteger registrations = new AtomicInteger();

        private TestPlaceholder(@NotNull String identifier, @Nullable List<String> legacyIdentifiers, @Nullable Supplier<List<Parameter>> parameters) {
            super(identifier);
            this.legacyIdentifiers = Objects.requireNonNullElse(legacyIdentifiers, List.of());
            this.parameters = Objects.requireNonNullElse(parameters, List::of);
        }

        @Override
        public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
            return dps.params.get("first") + "|" + dps.params.get("second");
        }

        @Override
        public @NotNull List<PlaceholderAvailability> getAvailability() {
            return List.of(PlaceholderAvailability.EVERYWHERE);
        }

        @Override
        public @NotNull List<Parameter> getParameters() {
            return this.parameters.get();
        }

        @Override
        public @NotNull List<String> getLegacyIdentifiers() {
            return this.legacyIdentifiers;
        }

        @Override
        public void onRegistered() {
            this.registrations.incrementAndGet();
        }

        @Override
        public @NotNull String getDisplayName() {
            return this.getIdentifier();
        }

        @Override
        public @Nullable String getDescription() {
            return null;
        }

        @Override
        public @NotNull Category getCategory() {
            return Category.ADVANCED;
        }

    }

}
