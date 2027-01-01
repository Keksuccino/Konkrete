package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The variables themselves and how they get resolved together with the ones of mods. The parser is covered by {@link PlaceholderParserLocalVariablesTest}.
 */
class LocalVariablesTest {

    private VariableSource source;

    @AfterEach
    void removeSource() {
        if (this.source != null) VariableReferences.removeSource(this.source);
    }

    private void addModVariables(@NotNull Map<String, String> variables) {
        this.source = (text, nameStart) -> {
            String name = VariableReferences.findLongestName(text, nameStart, variables.keySet(), Function.identity());
            return (name != null) ? new VariableReferences.Reference(name.length(), variables.get(name)) : null;
        };
        VariableReferences.addSource(this.source);
    }

    @Test
    void longestNameWinsAndLocalOnesWinSharedNames() {
        this.addModVariables(Map.of("value", "mod", "value_backup", "mod backup", "coins", "mod coins"));
        LocalVariables variables = LocalVariables.builder().variable("value", () -> "local").variable("coins_record", () -> "local record").build();
        assertEquals("local|mod backup|mod coins|local record|$$other", VariableReferences.resolve("$$value|$$value_backup|$$coins|$$coins_record|$$other", variables));
        assertEquals("mod|mod backup", VariableReferences.resolve("$$value|$$value_backup", LocalVariables.EMPTY));
    }

    @Test
    void valuesAreNotSearchedForReferencesAgain() {
        this.addModVariables(Map.of("mod", "$$local", "mod_target", "wrong"));
        LocalVariables variables = LocalVariables.builder().variable("local", () -> "$$mod_target").variable("half", () -> "$$").build();
        assertEquals("$$mod_target|$$local|$$mod_target", VariableReferences.resolve("$$local|$$mod|$$halfmod_target", variables));
    }

    @Test
    void onlyUsedVariablesGetAskedForTheirValue() {
        this.addModVariables(Map.of("value_backup", "mod backup"));
        AtomicInteger asked = new AtomicInteger();
        LocalVariables variables = LocalVariables.builder().variable("value", () -> String.valueOf(asked.incrementAndGet())).build();
        String unused = "value $$value_backup $$";
        assertEquals("value mod backup $$", VariableReferences.resolve(unused, variables));
        assertEquals(1, variables.getDefinitions().size());
        assertEquals(0, asked.get());
        assertEquals("1 2", VariableReferences.resolve("$$value $$value", variables));
    }

    @Test
    void brokenVariablesDontBreakTheText() {
        LocalVariables variables = LocalVariables.builder().variable("null", () -> null).variable("failing", () -> {
            throw new IllegalStateException("Test variable failure");
        }).variable("fine", () -> "ok").build();
        assertEquals("[] $$failing ok", VariableReferences.resolve("[$$null] $$failing $$fine", variables));
        assertEquals("", variables.get("null"));
        assertNull(variables.get("failing"));
        assertNull(variables.get("unknown"));
        assertEquals("ok", variables.get("fine"));
    }

    @Test
    void combiningChangesNoneOfBoth() {
        LocalVariables script = LocalVariables.builder().variable("value", () -> "script").variable("index", () -> "script index").build();
        LocalVariables loop = LocalVariables.builder().variable("index", () -> "loop index").variable("entry", () -> "loop entry").build();
        LocalVariables combined = script.with(loop);
        assertEquals("script, loop index, loop entry", VariableReferences.resolve("$$value, $$index, $$entry", combined));
        assertEquals("script index", script.get("index"));
        assertNull(script.get("entry"));
        assertNull(loop.get("value"));
        assertSame(loop, LocalVariables.EMPTY.with(loop));
        assertSame(loop, loop.with(LocalVariables.EMPTY));
    }

    @Test
    void laterChangesOfTheMapAndTheBuilderDontMatter() {
        Map<String, Supplier<String>> values = new HashMap<>(Map.of("first", () -> "1"));
        LocalVariables ofMap = LocalVariables.of(values);
        values.put("second", () -> "2");
        assertNull(ofMap.get("second"));
        LocalVariables.Builder builder = LocalVariables.builder();
        assertTrue(builder.build().isEmpty());
        LocalVariables ofBuilder = builder.variable("first", () -> "1").build();
        builder.variable("second", () -> "2");
        assertFalse(ofBuilder.isEmpty());
        assertNull(ofBuilder.get("second"));
    }

    @Test
    void definitionsDescribeAllVariablesInTheirOrder() {
        Parameter definition = Parameter.builder("volume", ParameterType.DECIMAL).range(0, 1).example("0.5").build();
        List<Parameter> definitions = LocalVariables.builder().variable("z", () -> "").variable(definition, () -> "0.8").variable("a", () -> "").build().getDefinitions();
        assertEquals(List.of("z", "volume", "a"), definitions.stream().map(Parameter::getName).toList());
        assertSame(definition, definitions.get(1));
        assertEquals(ParameterType.TEXT, definitions.getFirst().getType());
    }

    @Test
    void sharedNamesInOneBuilderFail() {
        LocalVariables.Builder builder = LocalVariables.builder().variable("value", () -> "first");
        assertThrows(IllegalArgumentException.class, () -> builder.variable("value", () -> "second"));
        assertThrows(IllegalArgumentException.class, () -> builder.variable(Parameter.builder("value", ParameterType.TEXT).build(), () -> "second"));
        assertEquals("first", builder.build().get("value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "two words", "quo\"te", "$value", "a&b", "a{b}", "a\\b", "a\nb"})
    void invalidNamesFail(String name) {
        assertFalse(LocalVariables.isValidName(name));
        assertThrows(IllegalArgumentException.class, () -> LocalVariables.of(name, () -> ""));
        assertThrows(IllegalArgumentException.class, () -> LocalVariables.of(Map.of(name, () -> "")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"value", "Value_2-x.y", "1", "größe", "値"})
    void validNamesWork(String name) {
        assertEquals("[ok]", VariableReferences.resolve("[$$" + name + "]", LocalVariables.of(name, () -> "ok")));
    }

    @Test
    void legacyNamesWorkButNeverWin() {
        Parameter renamed = Parameter.builder("new_name", ParameterType.TEXT).legacyNames("old", "taken").build();
        LocalVariables variables = LocalVariables.builder().variable(renamed, () -> "renamed").variable("taken", () -> "real").variable("old_long", () -> "long").build();
        assertEquals("renamed renamed real long", VariableReferences.resolve("$$new_name $$old $$taken $$old_long", variables));
        assertEquals("renamed", variables.get("old"));
        assertEquals("real", variables.get("taken"));
        assertEquals(List.of("new_name", "taken", "old_long"), variables.getDefinitions().stream().map(Parameter::getName).toList());

        LocalVariables combined = variables.with(LocalVariables.of("old", () -> "other"));
        assertEquals("renamed other", VariableReferences.resolve("$$new_name $$old", combined));
    }

    @Test
    void filtersHideVariables() {
        Parameter renamed = Parameter.builder("new_name", ParameterType.TEXT).legacyNames("old").build();
        LocalVariables variables = LocalVariables.builder().variable(renamed, () -> "renamed").variable("added", () -> "added").build();
        LocalVariables onlyOld = variables.filter("old"::equals);
        assertEquals("$$new_name renamed $$added", VariableReferences.resolve("$$new_name $$old $$added", onlyOld));
        assertFalse(onlyOld.isEmpty());
        assertSame(LocalVariables.EMPTY, variables.filter(name -> false));
        assertEquals("added", variables.get("added"));
    }

}
