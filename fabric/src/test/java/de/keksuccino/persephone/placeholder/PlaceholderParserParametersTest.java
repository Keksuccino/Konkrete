package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;
import java.util.Map;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Reading the identifier and parameters of placeholders: values are kept exactly as they are at every nesting depth,
 * while structural whitespace between the tokens of a placeholder gets ignored.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserParametersTest {

    private static final String JOIN = "{\"placeholder\":\"" + TestPlaceholders.joinIdentifier() + "\"";
    private static final String LEGACY_NAMES_IDENTIFIER = "parameters_test_legacy_names";

    @BeforeAll
    static void registerPlaceholderWithLegacyNames() {
        Parameter text = Parameter.builder("text", ParameterType.TEXT).legacyNames("old", "very old").build();
        Parameter other = Parameter.builder("other", ParameterType.TEXT).build();
        PlaceholderRegistry.register("persephone_test", SimplePlaceholder.builder(LEGACY_NAMES_IDENTIFIER, Availability.EVERYWHERE, dps -> dps.params.toString()).parameter(text).parameter(other).build());
    }

    @Test
    void spacesInValuesAreKeptAtEveryNestingDepth() {
        assertEquals("hello big world", PlaceholderParser.replacePlaceholders(echo("hello big world")));
        assertEquals("hello big world", PlaceholderParser.replacePlaceholders(echo(echo("hello big world"))));
        assertEquals("a  b\tc", PlaceholderParser.replacePlaceholders(echo(echo(echo("a  b\tc")))));
        assertEquals("a b|c d", PlaceholderParser.replacePlaceholders(join(echo("a b"), echo(echo("c d")))));
    }

    @Test
    void lineBreakCodesInValuesAreKeptAtEveryNestingDepth() {
        assertEquals("a%n%b", PlaceholderParser.replacePlaceholders(echo("a%n%b")));
        assertEquals("a%n%b", PlaceholderParser.replacePlaceholders(echo(echo("a%n%b"))));
        assertEquals("a %n% b", PlaceholderParser.replacePlaceholders(echo(echo(echo("a %n% b")))));
    }

    @Test
    void spacesBetweenQuotesInValuesAreKept() {
        assertEquals("say \"hi there\" now", PlaceholderParser.replacePlaceholders(echo("say \"hi there\" now")));
        assertEquals("say \"hi there\" now", PlaceholderParser.replacePlaceholders(echo(echo("say \"hi there\" now"))));
    }

    @Test
    void structuralWhitespaceBetweenTokensIsIgnored() {
        String text = JOIN + " ,%n% \"values\" : {\n\t\"first\" : \"a b\" ,%n% \"second\":%n%\"c d\" \r\n} }";
        assertEquals("a b|c d", PlaceholderParser.replacePlaceholders(text));
    }

    @Test
    void loneOpeningBraceInValueKeepsAllValues() {
        assertEquals("x { y|z", PlaceholderParser.replacePlaceholders(join("x { y", "z")));
        assertEquals("x|{", PlaceholderParser.replacePlaceholders(join("x", "{")));
        assertEquals("{ {|{", PlaceholderParser.replacePlaceholders(join("{ {", "{")));
    }

    @Test
    void loneOpeningBraceInNestedValueIsKept() {
        assertEquals("x { y", PlaceholderParser.replacePlaceholders(echo(echo("x { y"))));
        assertEquals("x { y|z", PlaceholderParser.replacePlaceholders(join(echo("x { y"), "z")));
    }

    @Test
    void loneClosingBraceInValueIsKept() {
        assertEquals("x } y|z", PlaceholderParser.replacePlaceholders(join("x } y", "z")));
    }

    @Test
    void quotesInsideBraceBlocksOfValuesDoNotEndTheValue() {
        String json = "{\"first\":\"1\",\"second\":\"2\"}";
        assertEquals(json + "|z", PlaceholderParser.replacePlaceholders(join(json, "z")));
        assertEquals("a|b|c", PlaceholderParser.replacePlaceholders(join(join("a", "b"), "c")));
        assertEquals("a|b|c|d", PlaceholderParser.replacePlaceholders(join(join("a", "b"), join("c", "d"))));
    }

    @Test
    void parametersCanStandInAnyOrderAndUnknownOnesAreIgnored() {
        assertEquals("a|b", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"second\":\"b\",\"first\":\"a\"}}"));
        assertEquals("a|b", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"other\":\"x\",\"first\":\"a\",\"second\":\"b\"}}"));
        assertEquals("a|null", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"first\":\"a\"}}"));
    }

    @ParameterizedTest
    @CsvSource({"values, values", "values, params", "params, values", "params, params"})
    void bothNamesOfTheParametersCanGetMixed(String outerName, String innerName) {
        String inner = JOIN + ",\"" + innerName + "\":{\"first\":\"a\",\"second\":\"b\"}}";
        String outer = JOIN + ",\"" + outerName + "\":{\"first\":\"" + inner + "\",\"second\":\"" + echo("c") + "\"}}";
        assertEquals("a|b|c", PlaceholderParser.replacePlaceholders(outer));
        assertEquals("a|b|c a|b", PlaceholderParser.replacePlaceholders(outer + " " + inner));
        assertEquals(Map.of("first", inner, "second", echo("c")), parse(outer).getParameters());
    }

    @Test
    void writtenPlaceholdersOnlyHaveParams() {
        assertEquals(JOIN + ",\"params\":{\"first\":\"a\",\"second\":\"b\"}}", DeserializedPlaceholderString.of(TestPlaceholders.joinIdentifier(), "first", "a", "second", "b").toString());
        assertEquals(JOIN + "}", DeserializedPlaceholderString.of(TestPlaceholders.joinIdentifier()).toString());
    }

    /**
     * The last one counts if a parameter stands there twice, but legacy names never win over the real one.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"text\":\"a\"                                     | {text=a}",
            "\"old\":\"a\"                                      | {text=a}",
            "\"very old\":\"a\",\"other\":\"b\"                 | {text=a, other=b}",
            "\"text\":\"a\",\"other\":\"b\",\"text\":\"c\"      | {other=b, text=c}",
            "\"old\":\"a\",\"other\":\"b\",\"text\":\"c\"       | {other=b, text=c}",
            "\"text\":\"a\",\"other\":\"b\",\"old\":\"c\"       | {text=a, other=b}",
            "\"text\":\"a\",\"old\":\"b\"                       | {text=a}",
            "\"old\":\"b\",\"text\":\"a\"                       | {text=a}",
            "\"old\":\"b\",\"text\":\"a\",\"very old\":\"c\"    | {text=a}",
            "\"old\":\"a\",\"very old\":\"b\"                   | {text=b}",
            "\"very old\":\"a\",\"old\":\"b\"                   | {text=b}",
            "\"text\":\"a\",\"text\":\"b\"                      | {text=b}",
            "\"text\":\"\",\"old\":\"b\"                        | {text=}",
            "\"unknown\":\"a\"                                  | {}"
    })
    void legacyNamesLeadToTheRealParameter(String parameters, String expected) {
        assertEquals(expected, PlaceholderParser.replacePlaceholders("{\"placeholder\":\"" + LEGACY_NAMES_IDENTIFIER + "\",\"params\":{" + parameters + "}}"));
    }

    @Test
    void legacyNamesCanHavePlaceholdersInTheirValues() {
        String nested = "{\"placeholder\":\"" + LEGACY_NAMES_IDENTIFIER + "\",\"values\":{\"old\":\"" + echo("a") + "\"}}";
        assertEquals("{text={text=a}}", PlaceholderParser.replacePlaceholders("{\"placeholder\":\"" + LEGACY_NAMES_IDENTIFIER + "\",\"values\":{\"very old\":\"" + nested + "\"}}"));
    }

    @Test
    void emptyAndEscapedValuesAreKeptAsTheyAre() {
        assertEquals("|z", PlaceholderParser.replacePlaceholders(join("", "z")));
        assertEquals("a\\\"b|z", PlaceholderParser.replacePlaceholders(join("a\\\"b", "z")));
        assertEquals("a\\{b|z", PlaceholderParser.replacePlaceholders(join("a\\{b", "z")));
    }

    @Test
    void valueWithoutEndIsMissing() {
        Map<String, String> parameters = parse(JOIN + ",\"values\":{\"first\":\"a\" x}}").getParameters();
        assertNotNull(parameters);
        assertNull(parameters.get("first"));
        assertEquals(Map.of(), parse(JOIN + "}").getParameters());
    }

    @Test
    void parametersOfParsedPlaceholderHaveTheRawValues() {
        ParsedPlaceholder parsed = parse(join(echo("a  b"), "c%n%d"));
        assertEquals(TestPlaceholders.joinIdentifier(), parsed.getIdentifier());
        assertEquals(Map.of("first", echo("a  b"), "second", "c%n%d"), parsed.getParameters());
    }

    @Test
    void identifierGetsReadAroundStructuralWhitespace() {
        assertEquals(TestPlaceholders.echoIdentifier(), parse("{ \"placeholder\" :%n% \"" + TestPlaceholders.echoIdentifier() + "\" , \"values\":{\"text\":\"x\"}}").getIdentifier());
        assertEquals(" spaced id ", parse("{\"placeholder\":\" spaced id \"}").getIdentifier());
        assertNull(parse("{\"placeholder\":\"\"}").getIdentifier());
    }

    @Test
    void unknownPlaceholderHasNoParametersAndStaysAsItIs() {
        String text = "{\"placeholder\":\"parameters_test_unknown\",\"values\":{\"text\":\"x\"}}";
        ParsedPlaceholder parsed = parse(text);
        assertEquals("parameters_test_unknown", parsed.getIdentifier());
        assertNull(parsed.getPlaceholder());
        assertNull(parsed.getParameters());
        assertEquals(text, PlaceholderParser.replacePlaceholders(text));
    }

    @NotNull
    private static ParsedPlaceholder parse(@NotNull String text) {
        List<ParsedPlaceholder> found = PlaceholderParser.findPlaceholders(text);
        assertEquals(1, found.size(), text);
        return found.get(0);
    }

}
