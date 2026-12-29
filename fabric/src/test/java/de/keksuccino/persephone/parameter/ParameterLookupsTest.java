package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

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
        ParameterLookup lookup = context -> ENTRIES;
        assertNull(ParameterLookups.get(id));
        ParameterLookups.register(id, lookup);
        assertThrows(IllegalStateException.class, () -> ParameterLookups.register(id, context -> List.of()));
        assertSame(lookup, ParameterLookups.get(id));
    }

    @Test
    void newValuesStartWithTheFirstEntry() {
        Identifier id = id("first_entry");
        Parameter parameter = Parameter.builder("a", ParameterType.LOOKUP).lookup(id).build();
        // Nothing got registered yet
        assertEquals(List.of(), parameter.getLookupEntries(null));
        assertEquals("", parameter.getDefaultValue(null));
        ParameterLookups.register(id, context -> ENTRIES);
        assertEquals(ENTRIES, parameter.getLookupEntries(null));
        assertEquals("first", parameter.getDefaultValue(null));
        assertEquals("", parameter.getDefaultValue());
        assertEquals("first", Parameter.builder("a", ParameterType.TEXT).lookup(id).build().getDefaultValue(null));
    }

    @Test
    void ownDefaultValuesWin() {
        Identifier id = id("own_default");
        ParameterLookups.register(id, context -> {
            throw new AssertionError("Nothing needs the entries");
        });
        Parameter.Builder builder = Parameter.builder("a", ParameterType.LOOKUP).lookup(id);
        assertEquals("own", builder.defaultValue("own").build().getDefaultValue(null));
        assertEquals("", builder.defaultValue("").build().getDefaultValue(null));
        assertEquals("", builder.build().toBuilder().build().getDefaultValue(null));
    }

    @Test
    void lookupsKnowTheParameterAndTheEditor() {
        Identifier id = id("context");
        List<ParameterLookup.Context> contexts = new ArrayList<>();
        ParameterLookups.register(id, context -> {
            contexts.add(context);
            return List.of();
        });
        Parameter parameter = Parameter.builder("a", ParameterType.ELEMENT_ID).lookup(id).elementKinds("button").build();
        Object editor = new Object();
        assertEquals("", parameter.getDefaultValue(editor));
        assertEquals(List.of(), parameter.getLookupEntries(null));
        assertEquals(List.of(new ParameterLookup.Context(parameter, editor), new ParameterLookup.Context(parameter, null)), contexts);
    }

    @Test
    void parametersWithoutLookupHaveNoEntries() {
        assertEquals(List.of(), Parameter.builder("a", ParameterType.TEXT).build().getLookupEntries(null));
        assertEquals("", Parameter.builder("a", ParameterType.TEXT).build().getDefaultValue(null));
        assertEquals("b", Parameter.builder("a", ParameterType.TEXT).defaultValue("b").build().getDefaultValue(null));
    }

    @NotNull
    private static Identifier id(@NotNull String name) {
        return Identifier.fromNamespaceAndPath("persephone_test", "parameter_lookups/" + name);
    }

}
