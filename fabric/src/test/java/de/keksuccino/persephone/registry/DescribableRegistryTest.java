package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterList;
import de.keksuccino.persephone.parameter.ParameterType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DescribableRegistryTest {

    private static final String MOD_ID = "persephone_test";
    private static final Parameter PARAMETER = Parameter.builder("a", ParameterType.TEXT).build();

    private final DescribableRegistry<TestEntry> registry = new DescribableRegistry<>("test entry");

    @Test
    void findsRegisteredEntries() {
        assertEquals(List.of(), this.registry.getAll());
        TestEntry first = this.register(new TestEntry("mymod_first-1"));
        TestEntry second = this.register(new TestEntry("2"));
        assertSame(first, this.registry.get("mymod_first-1"));
        assertSame(second, this.registry.get("2"));
        assertEquals(new DescribableRegistry.Registration<>(MOD_ID, second, ParameterList.EMPTY), this.registry.getRegistration("2"));
        assertEquals(List.of(first, second), this.registry.getAll());
        this.registry.getAll().clear();
        assertEquals(2, this.registry.getAll().size());
        for (String missing : new String[]{null, "", "MYMOD_FIRST-1", " 2"}) {
            assertNull(this.registry.get(missing), missing);
            assertNull(this.registry.getRegistration(missing), missing);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a b", "MyMod", "mymod:a", "mymod.a", "a/b", "ä", "a\"b", "a\n", "\u0660"})
    void rejectsInvalidIdentifiers(String identifier) {
        this.assertRejected(IllegalArgumentException.class, new TestEntry(identifier, "rejected"));
    }

    @Test
    void legacyIdentifiersCanHaveNearlyAllCharacters() {
        String[] legacyIdentifiers = {" ", "Old Name", "mymod:old", "ä.ß/\\", "a\nb", "\uD83D\uDE00", "'old'"};
        TestEntry entry = this.register(new TestEntry("new", legacyIdentifiers));
        for (String identifier : legacyIdentifiers) assertSame(entry, this.registry.get(identifier), identifier);
        assertEquals(List.of(entry), this.registry.getAll());
        this.assertRejected(IllegalArgumentException.class, new TestEntry("other", "rejected", ""));
        this.assertRejected(IllegalArgumentException.class, new TestEntry("other", "rejected", "a\"b"));
    }

    @Test
    void rejectsIdentifiersThatAlreadyExist() {
        TestEntry entry = this.register(new TestEntry("a"));
        this.assertRejected(IllegalStateException.class, new TestEntry("a", "rejected"));
        assertThrows(IllegalStateException.class, () -> this.registry.register(MOD_ID, entry));
        assertEquals(1, entry.registeredCalls.get());
        assertSame(entry, this.registry.get("a"));
    }

    @Test
    void rejectsInvalidParameters() {
        TestEntry sameNames = new TestEntry("a", "rejected");
        sameNames.parameters = List.of(PARAMETER, PARAMETER);
        this.assertRejected(IllegalArgumentException.class, sameNames);
        TestEntry missingDependency = new TestEntry("a", "rejected");
        missingDependency.parameters = List.of(Parameter.builder("b", ParameterType.TEXT).onlyWhen("missing", "x").build());
        this.assertRejected(IllegalArgumentException.class, missingDependency);
        // The identifier is still free
        this.register(new TestEntry("a"));
    }

    @Test
    void identifiersWinOverLegacyOnesInEveryOrder() {
        TestEntry legacyFirst = this.register(new TestEntry("legacy_first", "contested_late"));
        assertSame(legacyFirst, this.registry.get("contested_late"));
        TestEntry late = this.register(new TestEntry("contested_late"));
        assertSame(late, this.registry.get("contested_late"));
        TestEntry early = this.register(new TestEntry("contested_early"));
        TestEntry legacyLast = this.register(new TestEntry("legacy_last", "contested_early", "contested_late", "own"));
        assertSame(early, this.registry.get("contested_early"));
        assertSame(late, this.registry.get("contested_late"));
        assertSame(legacyLast, this.registry.get("own"));
        assertSame(legacyFirst, this.registry.get("legacy_first"));
        assertEquals(List.of(legacyFirst, late, early, legacyLast), this.registry.getAll());
        this.assertRejected(IllegalStateException.class, new TestEntry("contested_late", "rejected"));
    }

    @Test
    void theFirstEntryKeepsALegacyIdentifier() {
        TestEntry first = this.register(new TestEntry("first", "old", "old", "first"));
        TestEntry second = this.register(new TestEntry("second", "old", "older"));
        assertSame(first, this.registry.get("old"));
        assertSame(first, this.registry.get("first"));
        assertSame(second, this.registry.get("older"));
    }

    @Test
    void tellsEntriesOnceAfterTheyCanBeFound() {
        TestEntry entry = new TestEntry("a", "old");
        TestEntry nested = new TestEntry("nested");
        entry.onRegistered = () -> {
            assertSame(entry, this.registry.get("a"));
            assertSame(entry, this.registry.get("old"));
            assertEquals(1L, this.registry.getRevision());
            this.register(nested);
        };
        this.register(entry);
        this.registry.get("a");
        assertEquals(1, entry.registeredCalls.get());
        assertEquals(1, nested.registeredCalls.get());
        assertEquals(List.of(entry, nested), this.registry.getAll());
    }

    @Test
    void theRevisionIncreasesWithEveryRegistration() {
        long revision = this.registry.getRevision();
        for (int i = 0; i < 3; i++) {
            this.register(new TestEntry("entry_" + i));
            assertTrue(this.registry.getRevision() > revision);
            revision = this.registry.getRevision();
        }
        this.registry.getAll();
        this.registry.getByCategory(null);
        assertEquals(revision, this.registry.getRevision());
    }

    @Test
    void readsParametersOnlyOnce() {
        TestEntry entry = new TestEntry("a");
        entry.parameters = List.of(PARAMETER);
        this.register(entry);
        ParameterList parameters = this.registry.getParameters(entry);
        assertEquals(List.of(PARAMETER), parameters.asList());
        assertSame(parameters, this.registry.getParameters(entry));
        assertSame(parameters, this.registry.getRegistration("a").parameters());
        assertEquals(1, entry.parameterReads.get());
        assertEquals(1, entry.legacyIdentifierReads.get());
    }

    @Test
    void readsParametersOfEntriesThatAreNotRegistered() {
        this.register(new TestEntry("same", "old"));
        for (String identifier : List.of("same", "old", "other", "Not Valid")) {
            TestEntry entry = new TestEntry(identifier);
            entry.parameters = List.of(PARAMETER);
            assertEquals(List.of(PARAMETER), this.registry.getParameters(entry).asList(), identifier);
        }
        assertEquals(1, this.registry.getAll().size());
    }

    /**
     * Also checks that the failed registration changed nothing.
     *
     * @param entry If it has valid legacy identifiers, one of them has to be {@code rejected}.
     */
    private void assertRejected(@NotNull Class<? extends Exception> exception, @NotNull TestEntry entry) {
        long revision = this.registry.getRevision();
        List<TestEntry> entries = this.registry.getAll();
        TestEntry existing = this.registry.get(entry.getIdentifier());
        assertThrows(exception, () -> this.registry.register(MOD_ID, entry));
        assertEquals(revision, this.registry.getRevision());
        assertEquals(entries, this.registry.getAll());
        assertSame(existing, this.registry.get(entry.getIdentifier()));
        assertNull(this.registry.get("rejected"));
        assertEquals(0, entry.registeredCalls.get());
    }

    @NotNull
    private TestEntry register(@NotNull TestEntry entry) {
        this.registry.register(MOD_ID, entry);
        return entry;
    }

}
