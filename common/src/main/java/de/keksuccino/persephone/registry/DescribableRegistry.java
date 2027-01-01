package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.ParameterList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Holds everything of one kind that people can pick from a list, from all mods. Create one for every own kind of thing that other mods should be able to add something to:
 *
 * <pre>{@code
 * public static final DescribableRegistry<Quest> QUESTS = new DescribableRegistry<>("quest");
 *
 * // While the game starts
 * QUESTS.register("mymod", new DragonQuest());
 * // When a list opens
 * Map<Category, List<Quest>> quests = QUESTS.getByCategory();
 * }</pre>
 *
 * <p>Entries have to implement {@link Describable}. Placeholders, conditions and events already have their own registry, so register them in the {@link de.keksuccino.persephone.placeholder.PlaceholderRegistry}, the
 * {@link de.keksuccino.persephone.condition.ConditionRegistry} and the {@link de.keksuccino.persephone.event.EventRegistry}.</p>
 *
 * <p>All methods work in every thread, and {@link #get(String)} is fast enough for every frame.</p>
 */
public final class DescribableRegistry<T extends Describable> {

    private static final Comparator<String> NAME_ORDER = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private final String kind;
    private final Object registrationLock = new Object();
    /**
     * Never gets changed. Registering something copies it, changes the copy while holding the lock, and then replaces this field, so lookups need no lock and always see a complete registry.
     */
    private volatile Snapshot<T> snapshot = new Snapshot<>(0L, Map.of(), List.of());

    /**
     * @param kind What the registry contains, for errors, for example {@code placeholder}.
     */
    public DescribableRegistry(@NotNull String kind) {
        this.kind = Objects.requireNonNull(kind);
    }

    // ---------------------------------------- Registration ----------------------------------------

    /**
     * Adds an entry, which stays registered until the game closes. Reads its legacy identifiers and parameters once, and calls {@link Describable#onRegistered()} at the end.
     *
     * @param modId The mod that adds the entry.
     * @throws IllegalArgumentException If something about the entry isn't valid, for example its identifier.
     * @throws IllegalStateException If there already is an entry with the same identifier.
     */
    public void register(@NotNull String modId, @NotNull T entry) {
        Objects.requireNonNull(modId);
        String identifier = checkIdentifier(this.kind, entry.getIdentifier());
        List<String> legacyIdentifiers = List.copyOf(entry.getLegacyIdentifiers());
        for (String legacyIdentifier : legacyIdentifiers) {
            if (legacyIdentifier.isEmpty() || (legacyIdentifier.indexOf('"') >= 0)) throw new IllegalArgumentException("[PERSEPHONE] The old identifiers of the " + this.kind + " '" + identifier + "' can't be empty or have quotes in them: " + legacyIdentifier);
        }
        Registration<T> registration = new Registration<>(modId, entry, this.readParameters(entry));
        synchronized (this.registrationLock) {
            Snapshot<T> current = this.snapshot;
            Registration<T> existing = current.lookup().get(identifier);
            if ((existing != null) && existing.entry().getIdentifier().equals(identifier)) throw new IllegalStateException("[PERSEPHONE] A " + this.kind + " with the identifier '" + identifier + "' is already registered!");
            Map<String, Registration<T>> lookup = new HashMap<>(current.lookup());
            // Identifiers always win over legacy ones, so they replace a legacy identifier of an earlier entry
            lookup.put(identifier, registration);
            // The first entry keeps a legacy identifier, and normal identifiers never get replaced by one
            for (String legacyIdentifier : legacyIdentifiers) lookup.putIfAbsent(legacyIdentifier, registration);
            List<T> entries = new ArrayList<>(current.entries().size() + 1);
            entries.addAll(current.entries());
            entries.add(entry);
            this.snapshot = new Snapshot<>(current.revision() + 1L, lookup, List.copyOf(entries));
        }
        entry.onRegistered();
    }

    @NotNull
    static String checkIdentifier(@NotNull String kind, @NotNull String identifier) {
        boolean valid = !identifier.isEmpty();
        for (int i = 0; valid && (i < identifier.length()); i++) {
            char c = identifier.charAt(i);
            valid = ((c >= 'a') && (c <= 'z')) || ((c >= '0') && (c <= '9')) || (c == '_') || (c == '-');
        }
        if (!valid) throw new IllegalArgumentException("[PERSEPHONE] The identifier of a " + kind + " can only have the characters a-z, 0-9, _ and -, but it is '" + identifier + "'!");
        return identifier;
    }

    @NotNull
    private ParameterList readParameters(@NotNull T entry) {
        try {
            return ParameterList.of(entry.getParameters());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("[PERSEPHONE] The parameters of the " + this.kind + " '" + entry.getIdentifier() + "' aren't valid!", ex);
        }
    }

    // ---------------------------------------- Lookup ----------------------------------------

    /**
     * @return The entry with that identifier or, if there is none, the first registered one that has it as legacy identifier.
     */
    @Nullable
    public T get(@Nullable String identifier) {
        Registration<T> registration = this.getRegistration(identifier);
        return (registration != null) ? registration.entry() : null;
    }

    /**
     * Like {@link #get(String)}, but with everything the registry knows about the entry.
     */
    @Nullable
    public Registration<T> getRegistration(@Nullable String identifier) {
        return (identifier != null) ? this.snapshot.lookup().get(identifier) : null;
    }

    /**
     * Returns the parameters of the entry without reading them again. Also works for entries that aren't registered.
     */
    @NotNull
    public ParameterList getParameters(@NotNull T entry) {
        Registration<T> registration = this.getRegistration(entry.getIdentifier());
        return ((registration != null) && (registration.entry() == entry)) ? registration.parameters() : this.readParameters(entry);
    }

    /**
     * @return A new list with all entries, in the order they got registered.
     */
    @NotNull
    public List<T> getAll() {
        return new ArrayList<>(this.snapshot.entries());
    }

    /**
     * Collects all entries for a list where someone can pick one. Skips the ones that don't want to show up there, see {@link Describable#isShownInLists()}.
     *
     * @return Categories and entries are sorted by their name in the current language, with {@link Category#OTHER} at the end.
     */
    @NotNull
    public Map<Category, List<T>> getByCategory() {
        // Names get translated every time something asks for them, so this only does it once for every entry
        Map<Category, List<NamedEntry<T>>> categories = new HashMap<>();
        for (T entry : this.snapshot.entries()) {
            if (entry.isShownInLists()) categories.computeIfAbsent(entry.getCategory(), ignored -> new ArrayList<>()).add(new NamedEntry<>(entry.getDisplayName(), entry));
        }
        // Different categories can have the same name
        Map<NamedCategory, Category> sortedCategories = new TreeMap<>(Comparator.comparing(NamedCategory::isOther).thenComparing(NamedCategory::name, NAME_ORDER).thenComparing(NamedCategory::identifier));
        for (Category category : categories.keySet()) sortedCategories.put(new NamedCategory(category == Category.OTHER, category.getDisplayName(), category.getIdentifier()), category);
        Map<Category, List<T>> sorted = new LinkedHashMap<>();
        for (Category category : sortedCategories.values()) {
            List<NamedEntry<T>> entries = categories.get(category);
            entries.sort(Comparator.comparing((NamedEntry<T> entry) -> entry.name(), NAME_ORDER).thenComparing(entry -> entry.entry().getIdentifier()));
            List<T> sortedEntries = new ArrayList<>(entries.size());
            for (NamedEntry<T> entry : entries) sortedEntries.add(entry.entry());
            sorted.put(category, sortedEntries);
        }
        return sorted;
    }

    /**
     * Increases with every registration, so caches that looked up identifiers can tell when they have to do it again.
     */
    public long getRevision() {
        return this.snapshot.revision();
    }

    /**
     * @param modId The mod that added the entry.
     */
    public record Registration<T>(@NotNull String modId, @NotNull T entry, @NotNull ParameterList parameters) {
    }

    /**
     * Never changed after it got published. The lookup map holds normal and legacy identifiers.
     */
    private record Snapshot<T>(long revision, @NotNull Map<String, Registration<T>> lookup, @NotNull List<T> entries) {
    }

    private record NamedEntry<T>(@NotNull String name, @NotNull T entry) {
    }

    private record NamedCategory(boolean isOther, @NotNull String name, @NotNull String identifier) {
    }

}
