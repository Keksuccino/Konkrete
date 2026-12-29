package de.keksuccino.persephone.registry;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests {@link DescribableRegistry#getByCategory(Object)}. The categories have no translations, so their names come from their identifiers.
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
        assertEquals(List.of(FIRST, SAME_NAME_WITH_DASH, SAME_NAME, LAST, Category.OTHER), List.copyOf(this.registry.getByCategory(null).keySet()));
    }

    @Test
    void sortsEntriesByName() {
        for (String name : List.of("beta", "alpha", "Beta", "Gamma", "Alpha")) this.add("id_" + name.toLowerCase() + this.registry.getAll().size(), name, FIRST);
        this.add("id_2", "Same", FIRST);
        this.add("id_1", "same", FIRST);
        this.add("id_0", "same", FIRST);
        this.add("id_other", "0", Category.OTHER);
        Map<Category, List<TestEntry>> categories = this.registry.getByCategory(null);
        assertEquals(List.of("Alpha", "alpha", "Beta", "beta", "Gamma", "Same", "same", "same"), categories.get(FIRST).stream().map(TestEntry::getDisplayName).toList());
        assertEquals(List.of("id_2", "id_0", "id_1"), categories.get(FIRST).stream().map(TestEntry::getIdentifier).skip(5).toList());
        assertEquals(1, categories.get(Category.OTHER).size());
    }

    @Test
    void leavesOutHiddenEntriesAndEmptyCategories() {
        List<Object> editors = new ArrayList<>();
        TestEntry visible = this.add("visible", "Visible", FIRST);
        this.registry.register("persephone_test", new NamedEntry("only_in_text", "Only in Text", LAST) {

            @Override
            public boolean isShownIn(@Nullable Object editor) {
                editors.add(editor);
                return "text".equals(editor);
            }

        });
        assertEquals(Map.of(FIRST, List.of(visible)), this.registry.getByCategory(null));
        assertEquals(Map.of(FIRST, List.of(visible)), this.registry.getByCategory("screen"));
        assertEquals(List.of(FIRST, LAST), List.copyOf(this.registry.getByCategory("text").keySet()));
        assertEquals(3, editors.size());
        assertSame(null, editors.getFirst());
        assertEquals(2, this.registry.getAll().size());
        assertEquals(Map.of(), new DescribableRegistry<TestEntry>("test entry").getByCategory(null));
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
