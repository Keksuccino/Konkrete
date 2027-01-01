package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.capture;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.nestedParse;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.value;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Local variables in parsed texts. Most of them have the same texts with other values, so nothing that depends on them may get shared through the caches. These keep their results for the whole test.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserLocalVariablesTest {

    private static final LocalVariables FIRST = LocalVariables.of("value", () -> "1");
    private static final LocalVariables SECOND = LocalVariables.of("value", () -> "2");

    private VariableSource source;

    @BeforeEach
    void turnCachingOn() {
        TestPlaceholderCaching.on();
    }

    @AfterEach
    void removeSource() {
        if (this.source != null) VariableReferences.removeSource(this.source);
    }

    /** Adds a variable of a mod that is called "value" too. */
    private void addModValue() {
        this.source = (text, nameStart) -> text.startsWith("value", nameStart) ? new VariableReferences.Reference(5, "mod") : null;
        VariableReferences.addSource(this.source);
    }

    @NotNull
    private static String parse(@NotNull String text, @NotNull LocalVariables variables) {
        return PlaceholderParser.replacePlaceholders(text, variables, false);
    }

    @Test
    void nothingInValuesRunsAtTheTopLevel() {
        String evil = value("local_variables_evil") + " $$other &c";
        LocalVariables variables = LocalVariables.builder().variable("value", () -> evil).variable("other", () -> "wrong").build();
        assertEquals("§b" + evil + " ok", parse("&b$$value " + echo("ok"), variables));
        assertEquals("&b" + evil, PlaceholderParser.replacePlaceholders("&b$$value", variables, true));
        assertEquals(0, TestPlaceholders.evaluations("local_variables_evil"));
    }

    @Test
    void placeholdersGetTheValuesInTheirParameters() {
        LocalVariables variables = LocalVariables.builder().variable("value", () -> "a\"}} \"b &c").variable("other", () -> "x").build();
        assertEquals("captured", parse(capture("local_variables_parameter", "[$$value]"), variables));
        assertEquals("[a\"}} \"b &c]", TestPlaceholders.captured("local_variables_parameter").params.get("text"));
        assertEquals("x|x1", parse(join(echo(echo("$$other")), "$$other" + echo("1")), variables));
    }

    @Test
    void failingVariableStaysInTheText() {
        LocalVariables variables = LocalVariables.builder().variable("failing", () -> {
            throw new IllegalStateException("Test variable failure");
        }).variable("value", () -> "ok").build();
        assertEquals("$$failing ok ok", parse("$$failing $$value " + echo("$$value"), variables));
    }

    /** All of these texts resolve {@code $$value} in another place, and %s is a placeholder that returns {@code $$value}. */
    @ParameterizedTest
    @ValueSource(strings = {"$$value", "echo $$value", "echo echo $$value", "%s", "echo %s", "echo echo %s"})
    void resultsNeverGetSharedWithOtherVariables(String template) {
        for (boolean localFirst : List.of(true, false)) {
            String key = "local_variables_shared_" + template + localFirst;
            TestPlaceholders.setValue(key, "$$value");
            String text = template.substring(template.lastIndexOf(' ') + 1).replace("%s", value(key));
            for (int i = template.split(" ").length; i > 1; i--) text = echo(text);
            text = localFirst + " " + text;
            if (!localFirst) assertEquals("false $$value", PlaceholderParser.replacePlaceholders(text));
            assertEquals(localFirst + " 1", parse(text, FIRST));
            assertEquals(localFirst + " 2", parse(text, SECOND));
            assertEquals(localFirst + " $$value", PlaceholderParser.replacePlaceholders(text));
            assertEquals(localFirst + " 1", parse(text, FIRST));
        }
    }

    @Test
    void cachedParametersDontHideTheirReferences() {
        this.addModValue();
        TestPlaceholders.setValue("local_variables_hidden", "$$value");
        String parameter = value("local_variables_hidden");
        // The second text only gets "mod" from the cached parameter, so nothing in it looks like a reference anymore
        assertEquals("mod", PlaceholderParser.replacePlaceholders(echo(parameter)));
        assertEquals("mod!", PlaceholderParser.replacePlaceholders(echo(parameter) + "!"));
        assertEquals("1!", parse(echo(parameter) + "!", FIRST));
    }

    @Test
    void sharedReplacementsDontHideTheirReferences() {
        TestPlaceholders.setValue("local_variables_memo", "$$value");
        String placeholder = echo(value("local_variables_memo"));
        // Only one of both gets replaced, the other one shares its "1", which doesn't look like a reference anymore
        assertEquals("1|a 1", parse(join(placeholder, "a") + " " + placeholder, FIRST));
        assertEquals("1 1|b", parse(placeholder + " " + join(placeholder, "b"), FIRST));
        assertEquals("$$value|c", PlaceholderParser.replacePlaceholders(join(placeholder, "c")));
        assertEquals("2|d", parse(join(placeholder, "d"), SECOND));
    }

    @Test
    void textsWithoutReferencesShareTheirResults() {
        String key = "local_variables_cached";
        TestPlaceholders.setValue(key, "x");
        assertEquals("a x", parse("a " + value(key), FIRST));
        assertEquals("a x", PlaceholderParser.replacePlaceholders("a " + value(key)));
        assertEquals("a x", parse("a " + value(key), SECOND));
        assertEquals(1, TestPlaceholders.evaluations(key));
        // Also as parameter in a text that has a reference somewhere else
        assertEquals("1 x", parse("$$value " + echo(value(key)), FIRST));
        assertEquals("2 x", parse("$$value " + echo(value(key)), SECOND));
        assertEquals(2, TestPlaceholders.evaluations(key));
    }

    @Test
    void freshScopeWorksWithLocalVariables() {
        String key = "local_variables_fresh";
        String text = "a " + echo(value(key));
        String withReference = "$$value " + echo(value(key));
        TestPlaceholders.setValue(key, "old");
        assertEquals("a old", parse(text, FIRST));
        TestPlaceholders.setValue(key, "new");
        assertEquals("1 old", parse(withReference, FIRST));
        try (FreshValuesScope ignored = FreshValuesScope.enter()) {
            assertEquals("1 new", parse(withReference, FIRST));
            assertEquals("a new", parse(text, FIRST));
        }
        assertEquals("a new", PlaceholderParser.replacePlaceholders(text));
    }

    @Test
    void otherParsesDontKnowLocalVariables() {
        this.addModValue();
        TestPlaceholders.setValue("local_variables_nested", "$$value");
        assertEquals("1 mod", parse(value("local_variables_nested") + " " + nestedParse("local_variables_nested"), FIRST));
        assertEquals("mod", PlaceholderParser.preview("$$value").text());
    }

    @Test
    void emptyVariablesChangeNothing() {
        this.addModValue();
        String text = "&a$$value " + echo("&b");
        assertEquals("§amod §b", PlaceholderParser.replacePlaceholders(text, LocalVariables.EMPTY, false));
        assertEquals("&amod &b", PlaceholderParser.replacePlaceholders(text, LocalVariables.EMPTY, true));
        assertEquals("", PlaceholderParser.replacePlaceholders(null, FIRST, false));
        assertEquals(PlaceholderParser.getTextTooLongMessage(), parse("$$value" + "x".repeat(PlaceholderParser.MAX_TEXT_LENGTH), FIRST));
    }

}
