package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Lookups are global and can't get removed, so every test has its own IDs.
 */
class ParameterLookupsTest {

    private static final List<ParameterLookup.Entry> ENTRIES = List.of(new ParameterLookup.Entry("first", "First Entry"), ParameterLookup.Entry.of("second"));

    @Test
    void keepsTheFirstLookupWithAnId() {
        Identifier id = id("duplicate");
        ParameterLookup lookup = () -> ENTRIES;
        assertNull(ParameterLookups.get(id));
        ParameterLookups.register(id, lookup);
        assertThrows(IllegalStateException.class, () -> ParameterLookups.register(id, () -> List.of()));
        assertSame(lookup, ParameterLookups.get(id));
    }

    @Test
    void newValuesStartWithTheFirstEntry() {
        Identifier id = id("first_entry");
        Parameter parameter = Parameter.builder("a", ParameterType.LOOKUP).lookup(id).build();
        // Nothing got registered yet
        assertEquals(List.of(), parameter.getLookupEntries());
        assertEquals("", parameter.getInitialValue());
        ParameterLookups.register(id, () -> ENTRIES);
        assertEquals(ENTRIES, parameter.getLookupEntries());
        assertEquals("first", parameter.getInitialValue());
        assertEquals("", parameter.getDefaultValue());
        assertEquals("first", Parameter.builder("a", ParameterType.TEXT).lookup(id).build().getInitialValue());
    }

    @Test
    void ownDefaultValuesWin() {
        Identifier id = id("own_default");
        ParameterLookups.register(id, () -> {
            throw new AssertionError("Nothing needs the entries");
        });
        Parameter.Builder builder = Parameter.builder("a", ParameterType.LOOKUP).lookup(id);
        assertEquals("own", builder.defaultValue("own").build().getInitialValue());
        assertEquals("", builder.defaultValue("").build().getInitialValue());
        assertEquals("", builder.build().toBuilder().build().getInitialValue());
    }

    @Test
    void entriesAlwaysAreTheCurrentOnes() {
        Identifier id = id("current_entries");
        AtomicReference<List<ParameterLookup.Entry>> entries = new AtomicReference<>(List.of());
        ParameterLookups.register(id, entries::get);
        Parameter parameter = Parameter.builder("a", ParameterType.LOOKUP).lookup(id).build();
        assertEquals(List.of(), parameter.getLookupEntries());
        assertEquals("", parameter.getInitialValue());
        entries.set(ENTRIES);
        assertEquals(ENTRIES, parameter.getLookupEntries());
        assertEquals("first", parameter.getInitialValue());
    }

    @Test
    void entriesCanDependOnOtherParameters() {
        Identifier normal = id("dependent/normal");
        Identifier other = id("dependent/other");
        ParameterLookups.register(normal, () -> ENTRIES);
        ParameterLookups.register(other, () -> List.of(ParameterLookup.Entry.of("other")));
        Parameter type = Parameter.builder("type", ParameterType.CHOICE).options("block", "item").build();
        Parameter tag = Parameter.builder("tag", ParameterType.LOOKUP).lookup(normal).lookupWhen("type", "item", other).build();
        ParameterList parameters = ParameterList.of(List.of(type, tag));
        assertEquals(ENTRIES, parameters.getLookupEntries(tag, new ParameterValues()));
        assertEquals(List.of(ParameterLookup.Entry.of("other")), parameters.getLookupEntries(tag, new ParameterValues(Map.of("type", "item"))));
        assertEquals(List.of(), parameters.getLookupEntries(type, new ParameterValues()));
        assertEquals("first", tag.getInitialValue());
    }

    @Test
    void listsNeverStartWithAnEntryThatWouldBecomeMultipleOnes() {
        Identifier id = id("list_entry");
        ParameterLookups.register(id, () -> List.of(ParameterLookup.Entry.of(" "), ParameterLookup.Entry.of("a, b"), ParameterLookup.Entry.of("c")));
        Parameter.Builder builder = Parameter.builder("a", ParameterType.LOOKUP).lookup(id);
        assertEquals(" ", builder.build().getInitialValue());
        assertEquals("c", builder.list().build().getInitialValue());
        assertEquals("x, y", builder.defaultValue("x, y").build().getInitialValue());
    }

    @Test
    void parametersWithoutLookupHaveNoEntries() {
        assertEquals(List.of(), Parameter.builder("a", ParameterType.TEXT).build().getLookupEntries());
        assertEquals("", Parameter.builder("a", ParameterType.TEXT).build().getInitialValue());
        assertEquals("b", Parameter.builder("a", ParameterType.TEXT).defaultValue("b").build().getInitialValue());
    }

    @NotNull
    private static Identifier id(@NotNull String name) {
        return Identifier.fromNamespaceAndPath("persephone_test", "parameter_lookups/" + name);
    }

}
