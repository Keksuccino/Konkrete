package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.rendering.icon.MaterialIcons;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Categories are global and can't get removed, so every test has its own identifiers.
 */
class CategoryTest {

    @Test
    void builtInCategoriesAreComplete() {
        List<Category> categories = getBuiltInCategories();
        assertFalse(categories.isEmpty());
        assertTrue(Category.getAll().containsAll(categories));
        assertEquals(categories.size(), categories.stream().map(Category::getIdentifier).distinct().count());
        assertEquals(categories.size(), categories.stream().map(Category::getLocalizationKey).distinct().count());
        for (Category category : categories) {
            assertSame(category, Category.get(category.getIdentifier()));
            assertNotNull(MaterialIcons.get(category.getIconName()), () -> category + " has a missing icon");
        }
    }

    @Test
    void keepsTheFirstCategoryWithAnIdentifier() {
        assertNull(Category.get("category_test_duplicate"));
        Category category = Category.register("category_test_duplicate", "persephone_test.missing", "home");
        assertThrows(IllegalStateException.class, () -> Category.register("category_test_duplicate", "persephone_test.other", "save"));
        assertThrows(IllegalStateException.class, () -> Category.register(Category.PLAYER.getIdentifier(), "persephone_test.other", "save"));
        assertSame(category, Category.get("category_test_duplicate"));
        assertEquals("home", category.getIconName());
        assertEquals("persephone_test.missing", category.getLocalizationKey());
        assertEquals("Category Test Duplicate", category.getDisplayName());
        List<Category> all = Category.getAll();
        assertTrue(all.contains(category));
        assertEquals(all.size(), new HashSet<>(all).size());
        // The list belongs to the caller
        all.clear();
        assertTrue(Category.getAll().contains(category));
    }

    @Test
    void identifiersFollowTheSameRulesAsEverythingElse() {
        for (String identifier : List.of("", "Test", "a b", "a\"b", "mod:a")) assertThrows(IllegalArgumentException.class, () -> Category.register(identifier, "persephone_test.missing", "home"), identifier);
    }

    @NotNull
    private static List<Category> getBuiltInCategories() {
        return Arrays.stream(Category.class.getFields()).filter(field -> Modifier.isStatic(field.getModifiers()) && (field.getType() == Category.class)).map(field -> {
            try {
                return (Category) field.get(null);
            } catch (IllegalAccessException ex) {
                throw new AssertionError(ex);
            }
        }).toList();
    }

}
