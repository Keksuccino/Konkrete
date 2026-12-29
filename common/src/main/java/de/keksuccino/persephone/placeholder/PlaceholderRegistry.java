package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.ParameterList;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.registry.DescribableRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;

/**
 * All placeholders of all mods. Every text can use all of them, no matter which mod shows the text.
 */
public final class PlaceholderRegistry {

    private static final DescribableRegistry<Placeholder> REGISTRY = new DescribableRegistry<>("placeholder");

    private PlaceholderRegistry() {
    }

    /**
     * Placeholders stay registered until the game closes. Texts that already got parsed find the new placeholder too.
     *
     * @param modId The mod that adds the placeholder.
     * @throws IllegalArgumentException If the identifier has characters that aren't allowed, if the parameters aren't valid, or if the placeholder has no {@linkplain Placeholder#getAvailability() place where it works}.
     * @throws IllegalStateException If there already is a placeholder with the same identifier.
     */
    public static void register(@NotNull String modId, @NotNull Placeholder placeholder) {
        if (placeholder.getAvailability().isEmpty()) throw new IllegalArgumentException("[PERSEPHONE] The placeholder '" + placeholder.getIdentifier() + "' has to work somewhere!");
        REGISTRY.register(modId, placeholder);
    }

    /**
     * @return A new list with all placeholders, in the order they got registered.
     */
    @NotNull
    public static List<Placeholder> getPlaceholders() {
        return REGISTRY.getAll();
    }

    /**
     * Collects all placeholders for a list where someone can pick one. Skips the ones that don't want to show up there, see {@link Placeholder#isShownIn(Object)}.
     *
     * @param editor Where the picked placeholder gets added to, or NULL if that doesn't matter.
     * @return Categories and placeholders are sorted by their name in the current language, with {@link Category#OTHER} at the end.
     */
    @NotNull
    public static Map<Category, List<Placeholder>> getPlaceholdersByCategory(@Nullable Object editor) {
        return REGISTRY.getByCategory(editor);
    }

    /**
     * @return The placeholder with that identifier or, if there is none, the first registered one that has it as {@linkplain Placeholder#getLegacyIdentifiers() legacy identifier}.
     */
    @Nullable
    public static Placeholder getPlaceholder(@Nullable String identifier) {
        return REGISTRY.get(identifier);
    }

    /**
     * @return Everything the registry knows about the placeholder that {@link #getPlaceholder(String)} finds, like the mod that added it.
     */
    @Nullable
    public static DescribableRegistry.Registration<Placeholder> getRegistration(@Nullable String identifier) {
        return REGISTRY.getRegistration(identifier);
    }

    /**
     * Returns the parameters of the placeholder. They get read once when the placeholder gets registered, so parsing never calls {@link Placeholder#getParameters()} again.
     * Placeholders that aren't registered get asked directly.
     */
    @NotNull
    public static ParameterList getParameters(@NotNull Placeholder placeholder) {
        return REGISTRY.getParameters(placeholder);
    }

    /**
     * Increases with every registration, so caches that resolved placeholder identifiers can tell when they need to resolve them again.
     */
    static long getRevision() {
        return REGISTRY.getRevision();
    }

}
