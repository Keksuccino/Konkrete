package de.keksuccino.persephone.registry;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests {@link DescribableRegistry#getByCategory()}. The categories have no translations, so their names come from their identifiers.
 */
class DescribableRegistryCategoriesTest {

    private static final Category LAST = register("zz_registry_test_last");
    private static final Category FIRST = register("aa_registry_test_first");
    // Both have the same name
    private static final Category SAME_NAME = register("mm_registry_test");
    private static final Category SAME_NAME_WITH_DASH = register("mm-registry-test");

    private final DescribableRegistry<TestEntry> registry = new DescribableRegistry<>("test entry");

    @Test
    void sortsCategoriesByNameWithOtherAtTheEnd() {
        for (Category category : List.of(Category.OTHER, LAST, SAME_NAME, FIRST, SAME_NAME_WITH_DASH)) this.add(category.getIdentifier(), "Name", category);
        assertEquals(List.of(FIRST, SAME_NAME_WITH_DASH, SAME_NAME, LAST, Category.OTHER), List.copyOf(this.registry.getByCategory().keySet()));
    }

    @Test
    void sortsEntriesByName() {
        for (String name : List.of("beta", "alpha", "Beta", "Gamma", "Alpha")) this.add("id_" + name.toLowerCase() + this.registry.getAll().size(), name, FIRST);
        this.add("id_2", "Same", FIRST);
        this.add("id_1", "same", FIRST);
        this.add("id_0", "same", FIRST);
        this.add("id_other", "0", Category.OTHER);
        Map<Category, List<TestEntry>> categories = this.registry.getByCategory();
        assertEquals(List.of("Alpha", "alpha", "Beta", "beta", "Gamma", "Same", "same", "same"), categories.get(FIRST).stream().map(TestEntry::getDisplayName).toList());
        assertEquals(List.of("id_2", "id_0", "id_1"), categories.get(FIRST).stream().map(TestEntry::getIdentifier).skip(5).toList());
        assertEquals(1, categories.get(Category.OTHER).size());
    }

    @Test
    void leavesOutHiddenEntriesAndEmptyCategories() {
        AtomicBoolean shown = new AtomicBoolean(false);
        TestEntry visible = this.add("visible", "Visible", FIRST);
        this.registry.register("persephone_test", new NamedEntry("sometimes_hidden", "Sometimes Hidden", LAST) {

            @Override
            public boolean isShownInLists() {
                return shown.get();
            }

        });
        assertEquals(Map.of(FIRST, List.of(visible)), this.registry.getByCategory());
        assertEquals(2, this.registry.getAll().size());
        // Every new list asks again
        shown.set(true);
        assertEquals(List.of(FIRST, LAST), List.copyOf(this.registry.getByCategory().keySet()));
        assertEquals(Map.of(), new DescribableRegistry<TestEntry>("test entry").getByCategory());
    }

    @NotNull
    private TestEntry add(@NotNull String identifier, @NotNull String name, @NotNull Category category) {
        TestEntry entry = new NamedEntry(identifier, name, category);
        this.registry.register("persephone_test", entry);
        return entry;
    }

    @NotNull
    private static Category register(@NotNull String identifier) {
        return Category.register(identifier, "persephone_test.categories.missing", "home");
    }

    private static class NamedEntry extends TestEntry {

        private final String name;
        private final Category category;

        private NamedEntry(@NotNull String identifier, @NotNull String name, @NotNull Category category) {
            super(identifier);
            this.name = name;
            this.category = category;
        }

        @Override
        @NotNull
        public String getDisplayName() {
            return this.name;
        }

        @Override
        @NotNull
        public Category getCategory() {
            return this.category;
        }

    }

}
