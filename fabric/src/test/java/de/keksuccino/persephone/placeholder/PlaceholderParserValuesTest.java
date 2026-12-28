package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.List;
import java.util.Map;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Reading the identifier and values of placeholders: value content is kept exactly as it is at every nesting depth,
 * while structural whitespace between the tokens of a placeholder gets ignored.
 */
@ExtendWith(TestPlaceholderCaching.class)
class PlaceholderParserValuesTest {

    private static final String JOIN = "{\"placeholder\":\"" + TestPlaceholders.joinIdentifier() + "\"";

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
    void valuesCanStandInAnyOrderAndUnknownValueNamesAreIgnored() {
        assertEquals("a|b", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"second\":\"b\",\"first\":\"a\"}}"));
        assertEquals("a|b", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"other\":\"x\",\"first\":\"a\",\"second\":\"b\"}}"));
        assertEquals("a|null", PlaceholderParser.replacePlaceholders(JOIN + ",\"values\":{\"first\":\"a\"}}"));
    }

    @Test
    void emptyAndEscapedValuesAreKeptAsTheyAre() {
        assertEquals("|z", PlaceholderParser.replacePlaceholders(join("", "z")));
        assertEquals("a\\\"b|z", PlaceholderParser.replacePlaceholders(join("a\\\"b", "z")));
        assertEquals("a\\{b|z", PlaceholderParser.replacePlaceholders(join("a\\{b", "z")));
    }

    @Test
    void valueWithoutEndIsMissing() {
        Map<String, String> values = parse(JOIN + ",\"values\":{\"first\":\"a\" x}}").getValues();
        assertNotNull(values);
        assertNull(values.get("first"));
        assertEquals(Map.of(), parse(JOIN + "}").getValues());
    }

    @Test
    void valuesOfParsedPlaceholderAreTheRawValueTexts() {
        ParsedPlaceholder parsed = parse(join(echo("a  b"), "c%n%d"));
        assertEquals(TestPlaceholders.joinIdentifier(), parsed.getIdentifier());
        Map<String, String> values = parsed.getValues();
        assertNotNull(values);
        assertEquals(echo("a  b"), values.get("first"));
        assertEquals("c%n%d", values.get("second"));
    }

    @Test
    void identifierGetsReadAroundStructuralWhitespace() {
        assertEquals(TestPlaceholders.echoIdentifier(), parse("{ \"placeholder\" :%n% \"" + TestPlaceholders.echoIdentifier() + "\" , \"values\":{\"text\":\"x\"}}").getIdentifier());
        assertEquals(" spaced id ", parse("{\"placeholder\":\" spaced id \"}").getIdentifier());
        assertNull(parse("{\"placeholder\":\"\"}").getIdentifier());
    }

    @Test
    void unknownPlaceholderHasNoValuesAndStaysAsItIs() {
        String text = "{\"placeholder\":\"values_test_unknown\",\"values\":{\"text\":\"x\"}}";
        ParsedPlaceholder parsed = parse(text);
        assertEquals("values_test_unknown", parsed.getIdentifier());
        assertNull(parsed.getPlaceholder());
        assertNull(parsed.getValues());
        assertEquals(text, PlaceholderParser.replacePlaceholders(text));
    }

    @NotNull
    private static ParsedPlaceholder parse(@NotNull String text) {
        List<ParsedPlaceholder> found = PlaceholderParser.findPlaceholders(text);
        assertEquals(1, found.size(), text);
        return found.get(0);
    }

}
