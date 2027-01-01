package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParameterListTest {

    private static final Parameter MODE = Parameter.builder("mode", ParameterType.CHOICE).legacyNames("type").option("all").option("lines", "last_lines").defaultValue("all").build();
    private static final Parameter REGEX = Parameter.builder("use_regex", ParameterType.BOOLEAN).defaultValue("false").build();
    private static final Parameter COUNT = Parameter.builder("count", ParameterType.INTEGER).defaultValue("1").build();
    private static final Parameter NAME = Parameter.builder("name", ParameterType.TEXT).legacyNames("old_name", "Older Name").defaultValue("Steve").build();

    @Test
    void findsParametersByAllNames() {
        ParameterList list = ParameterList.of(List.of(MODE, REGEX, NAME));
        assertEquals(List.of(MODE, REGEX, NAME), list.asList());
        assertEquals(List.of("mode", "use_regex", "name"), list.getNames());
        assertEquals(6, list.getAcceptedNames().size());
        assertEquals(Set.of("mode", "type", "use_regex", "name", "old_name", "Older Name"), new HashSet<>(list.getAcceptedNames()));
        for (String name : List.of("name", "old_name", "Older Name")) assertSame(NAME, list.get(name));
        assertNull(list.get("NAME"));
        assertNull(list.get(""));
        assertFalse(list.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> list.asList().clear());
        assertThrows(UnsupportedOperationException.class, () -> list.iterator().remove());
    }

    @Test
    void emptyListsAreAlwaysTheSame() {
        assertSame(ParameterList.EMPTY, ParameterList.of(List.of()));
        assertTrue(ParameterList.EMPTY.isEmpty());
        assertEquals(List.of(), ParameterList.EMPTY.getAcceptedNames());
    }

    @Test
    void rejectsNamesThatExistMoreThanOnce() {
        assertRejected(NAME, text("name").build());
        assertRejected(NAME, text("old_name").build());
        assertRejected(text("old_name").build(), NAME);
        assertRejected(NAME, text("other").legacyNames("name").build());
        assertRejected(NAME, text("other").legacyNames("Older Name").build());
        assertRejected(text("other").legacyNames("other").build());
    }

    @Test
    void rejectsDependenciesOnMissingParametersAndValues() {
        assertRejected(NAME, text("other").onlyWhen("missing", "a").build());
        assertRejected(NAME, text("other").typeWhen("missing", "a", ParameterType.REGEX).build());
        assertRejected(NAME, text("other").onlyWhen("old_name", "a").build());
        // These would never be true
        for (String value : List.of("LINES", "last_lines", "linse")) assertRejected(MODE, text("other").onlyWhen("mode", value).build());
        for (String value : List.of("TRUE", "yes")) assertRejected(REGEX, text("other").typeWhen("use_regex", value, ParameterType.REGEX).build());
        assertRejected(COUNT, text("other").onlyWhen("count", " 5").build());
        assertRejected(MODE, text("other").lookupWhen("missing", "all", ParameterLookups.ITEMS).build());
        assertRejected(MODE, text("other").lookupWhen("mode", "last_lines", ParameterLookups.ITEMS).build());
        // The order doesn't matter
        Parameter dependent = text("other").onlyWhen("mode", "lines").build();
        ParameterList list = ParameterList.of(List.of(dependent, MODE));
        assertTrue(list.isUsed(dependent, values("mode", "lines")));
        assertFalse(list.isUsed(dependent, values("mode", "all")));
    }

    /**
     * Nobody knows if one entry or all of them have to fit.
     */
    @Test
    void nothingCanDependOnAList() {
        Parameter list = text("list").list().build();
        assertRejected(list, text("other").onlyWhen("list", "a").build());
        assertRejected(list, text("other").typeWhen("list", "a", ParameterType.REGEX).build());
        assertRejected(list, text("other").lookupWhen("list", "a", ParameterLookups.ITEMS).build());
        // Lists themselves can depend on everything else
        Parameter dependent = list.toBuilder().onlyWhen("mode", "lines").typeWhen("use_regex", "true", ParameterType.INTEGER).build();
        ParameterList parameters = ParameterList.of(List.of(MODE, REGEX, dependent));
        assertTrue(parameters.isUsed(dependent, values("mode", "lines")));
        assertEquals(ParameterType.INTEGER, parameters.getType(dependent, values("use_regex", "true")));
    }

    @Test
    void comparesConditionsTheSameWayAsValuesGetRead() {
        Parameter whenLines = text("a").onlyWhen("mode", "lines").build();
        Parameter whenAll = text("b").onlyWhen("mode", "all").build();
        Parameter whenRegex = text("c").onlyWhen("use_regex", "true").build();
        Parameter whenSteve = text("d").onlyWhen("name", "Steve", "Alex").build();
        ParameterList list = ParameterList.of(List.of(MODE, REGEX, NAME, whenLines, whenAll, whenRegex, whenSteve));
        for (String value : List.of("lines", " LINES\n", "Last_Lines")) {
            assertTrue(list.isUsed(whenLines, values("mode", value)), value);
            assertFalse(list.isUsed(whenAll, values("mode", value)), value);
        }
        // Invalid and missing values count as the default value
        for (ParameterValues values : List.of(values("mode", "unknown"), values("mode", ""), new ParameterValues())) {
            assertFalse(list.isUsed(whenLines, values));
            assertTrue(list.isUsed(whenAll, values));
            assertFalse(list.isUsed(whenRegex, values));
            assertTrue(list.isUsed(whenSteve, values));
        }
        for (String value : List.of("true", " TRUE", "t rue")) assertTrue(list.isUsed(whenRegex, values("use_regex", value)), value);
        for (String value : List.of("false", "yes", "")) assertFalse(list.isUsed(whenRegex, values("use_regex", value)), value);
        Parameter whenFive = text("e").onlyWhen("count", "5").build();
        ParameterList numbers = ParameterList.of(List.of(COUNT, whenFive));
        for (String value : List.of("5", " 5", "+5", "05")) assertTrue(numbers.isUsed(whenFive, values("count", value)), value);
        for (String value : List.of("6", "", "x")) assertFalse(numbers.isUsed(whenFive, values("count", value)), value);
        // Upper and lower case and whitespace matter for texts
        assertTrue(list.isUsed(whenSteve, values("name", "Alex")));
        for (String value : List.of("alex", "Alex ", "")) assertFalse(list.isUsed(whenSteve, values("name", value)), value);
    }

    @Test
    void allConditionsHaveToBeTrue() {
        Parameter dependent = text("other").onlyWhen("mode", "lines").onlyWhen("use_regex", "true").build();
        ParameterList list = ParameterList.of(List.of(MODE, REGEX, dependent));
        assertTrue(list.isUsed(dependent, values("mode", "lines", "use_regex", "true")));
        assertFalse(list.isUsed(dependent, values("mode", "lines", "use_regex", "false")));
        assertFalse(list.isUsed(dependent, values("mode", "all", "use_regex", "true")));
        assertTrue(list.isUsed(MODE, new ParameterValues()));
    }

    @Test
    void theFirstFittingConditionDecidesTheType() {
        Parameter search = text("search").typeWhen("use_regex", "true", ParameterType.REGEX).typeWhen("mode", "lines", ParameterType.INTEGER).build();
        ParameterList list = ParameterList.of(List.of(MODE, REGEX, search));
        assertEquals(ParameterType.TEXT, list.getType(search, new ParameterValues()));
        assertEquals(ParameterType.REGEX, list.getType(search, values("use_regex", " True")));
        assertEquals(ParameterType.INTEGER, list.getType(search, values("mode", "last_lines")));
        assertEquals(ParameterType.REGEX, list.getType(search, values("use_regex", "true", "mode", "lines")));
        assertEquals(ParameterType.BOOLEAN, list.getType(REGEX, values("use_regex", "true")));
    }

    @Test
    void theFirstFittingConditionDecidesTheLookup() {
        Parameter tag = text("tag").lookup(ParameterLookups.ITEMS).lookupWhen("mode", "lines", ParameterLookups.MODS).lookupWhen("use_regex", "true", ParameterLookups.KEYBINDS).build();
        ParameterList list = ParameterList.of(List.of(MODE, REGEX, tag));
        assertEquals(ParameterLookups.ITEMS, list.getLookup(tag, new ParameterValues()));
        assertEquals(ParameterLookups.MODS, list.getLookup(tag, values("mode", " Last_Lines")));
        assertEquals(ParameterLookups.KEYBINDS, list.getLookup(tag, values("use_regex", "TRUE")));
        assertEquals(ParameterLookups.MODS, list.getLookup(tag, values("mode", "lines", "use_regex", "true")));
        assertNull(list.getLookup(MODE, new ParameterValues()));
        // No normal lookup is needed, but then there are no suggestions if nothing fits
        Parameter withoutNormalOne = Parameter.builder("tag", ParameterType.LOOKUP).lookupWhen("mode", "lines", ParameterLookups.MODS).build();
        ParameterList other = ParameterList.of(List.of(MODE, withoutNormalOne));
        assertNull(other.getLookup(withoutNormalOne, new ParameterValues()));
        assertEquals(List.of(), other.getLookupEntries(withoutNormalOne, new ParameterValues()));
        assertEquals("", withoutNormalOne.getInitialValue());
    }

    @Test
    void renamesLegacyNames() {
        ParameterList list = ParameterList.of(List.of(MODE, NAME));
        Map<String, String> values = new LinkedHashMap<>();
        values.put("type", "lines");
        values.put("unknown", "1");
        values.put("Older Name", "Alex");
        assertEquals("{mode=lines, unknown=1, name=Alex}", list.toRealNames(values).toString());
        values.put("name", "Steve");
        assertEquals("{mode=lines, unknown=1, name=Steve}", list.toRealNames(values).toString());
        assertEquals("Steve", new ParameterValues(list.toRealNames(values)).getString(NAME));
        assertEquals(Map.of(), list.toRealNames(Map.of()));
    }

    @Test
    void knowsWhatParametersDependOn() {
        assertEquals(Set.of(), MODE.getDependencies());
        assertEquals(Set.of("mode", "use_regex"), text("other").onlyWhen("mode", "lines", "all").typeWhen("use_regex", "true", ParameterType.REGEX).typeWhen("mode", "all", ParameterType.INTEGER).build().getDependencies());
        // Suggestions never decide if a value is valid
        assertEquals(Set.of(), text("other").lookupWhen("mode", "lines", ParameterLookups.ITEMS).build().getDependencies());
    }

    private static void assertRejected(@NotNull Parameter... parameters) {
        assertThrows(IllegalArgumentException.class, () -> ParameterList.of(List.of(parameters)));
    }

    @NotNull
    private static Parameter.Builder text(@NotNull String name) {
        return Parameter.builder(name, ParameterType.TEXT);
    }

    @NotNull
    private static ParameterValues values(@NotNull String name, @NotNull String value) {
        return new ParameterValues(Map.of(name, value));
    }

    @NotNull
    private static ParameterValues values(@NotNull String firstName, @NotNull String firstValue, @NotNull String secondName, @NotNull String secondValue) {
        return new ParameterValues(Map.of(firstName, firstValue, secondName, secondValue));
    }

}
