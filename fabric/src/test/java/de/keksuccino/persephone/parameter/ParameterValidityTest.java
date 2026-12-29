package de.keksuccino.persephone.parameter;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link Parameter#isValid(String)} and with it the syntax of every {@link ParameterType}.
 */
class ParameterValidityTest {

    private static final Identifier LOOKUP = Identifier.fromNamespaceAndPath("persephone_test", "parameter_validity");
    private static final List<String> BLANK_TEXTS = List.of("", " ", "\t\r\n");

    @ParameterizedTest
    @EnumSource
    void everyTypeChecksItsSyntax(ParameterType type) {
        Parameter parameter = builder(type).build();
        for (String text : getValidTexts(type)) assertTrue(parameter.isValid(text), text);
        for (String text : getInvalidTexts(type)) assertFalse(parameter.isValid(text), text);
    }

    @ParameterizedTest
    @EnumSource
    void blankValuesNeedAnOptionalParameter(ParameterType type) {
        Parameter required = builder(type).build();
        Parameter optional = builder(type).optional().validator(text -> !text.isBlank()).build();
        assertTrue(optional.isValid(""));
        assertTrue(required.isMissing(null, type));
        // Spaces are a real text, and also something that regular expressions can look for
        boolean spacesCount = (type == ParameterType.TEXT) || (type == ParameterType.REGEX);
        for (String text : BLANK_TEXTS) {
            assertEquals(!spacesCount, required.isMissing(text, type));
            assertEquals(spacesCount, required.isValid(text));
            assertEquals(!spacesCount || text.isEmpty(), optional.isValid(text));
        }
    }

    /**
     * Editors check texts while people still write them.
     */
    @ParameterizedTest
    @EnumSource
    void survivesAllTexts(ParameterType type) {
        Parameter parameter = builder(type).build();
        String[] parts = {"$", ".", "..", "[", "]", "(", ")", "{", "}", "?", "*", "+", "-", "^", "~", "@", "'", "\"", "\\", "/", ":", ",", " ", "%", "|", "0", "9", "a", "E", "x", "sin", "http://", "&&", "=", "<", "ä", "\uD83D\uDE00", "\uD83D", "\u0000"};
        Random random = new Random(26L);
        for (int i = 0; i < 3000; i++) {
            StringBuilder text = new StringBuilder();
            for (int length = random.nextInt(1, 9); length > 0; length--) text.append(parts[random.nextInt(parts.length)]);
            assertDoesNotThrow(() -> parameter.isValid(text.toString()), () -> type + ": " + text);
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"INTEGER", "DECIMAL"})
    void numbersHaveToBeInRange(ParameterType type) {
        Parameter parameter = builder(type).range(-2.0D, 10.0D).build();
        for (String text : List.of("-2", " - 2", "0", "10")) assertTrue(parameter.isValid(text), text);
        for (String text : List.of("-3", "11", "10.5", "1000000000000")) assertFalse(parameter.isValid(text), text);
        Parameter onlyMin = builder(type).min(1.0D).build();
        assertTrue(onlyMin.isValid("1"));
        assertTrue(onlyMin.isValid("2147483647"));
        assertFalse(onlyMin.isValid("0"));
        // The limits are only there for editors
        assertEquals(99, new ParameterValues(Map.of("value", "99")).getInt(parameter));
    }

    @Test
    void wholeNumbersOnlyGetBiggerThanIntegersIfTheLimitsWantThat() {
        for (String text : List.of("2147483648", "-2147483649")) {
            assertFalse(builder(ParameterType.INTEGER).build().isValid(text), text);
            assertFalse(builder(ParameterType.INTEGER).range(Integer.MIN_VALUE, Integer.MAX_VALUE).build().isValid(text), text);
            assertTrue(builder(ParameterType.INTEGER).range(Long.MIN_VALUE, Long.MAX_VALUE).build().isValid(text), text);
            assertTrue(builder(ParameterType.DECIMAL).build().isValid(text), text);
        }
    }

    @Test
    void rejectsInvalidLimitsAndOptions() {
        assertRejected(builder(ParameterType.DECIMAL).range(5.0D, 1.0D));
        assertRejected(builder(ParameterType.DECIMAL).range(0.0D, 5.0D).min(10.0D));
        assertRejected(builder(ParameterType.DECIMAL).range(Double.NaN, 5.0D));
        assertRejected(builder(ParameterType.DECIMAL).min(Double.NaN));
        assertRejected(Parameter.builder("value", ParameterType.CHOICE));
        assertRejected(builder(ParameterType.CHOICE).option("MAX"));
        assertRejected(builder(ParameterType.CHOICE).option("min", "current"));
        assertRejected(builder(ParameterType.TEXT).typeWhen("other", "a", ParameterType.CHOICE));
        assertRejected(builder(ParameterType.TEXT).typeWhen("other", "a", ParameterType.LOOKUP));
    }

    private static void assertRejected(@NotNull Parameter.Builder builder) {
        assertThrows(IllegalArgumentException.class, builder::build);
    }

    @Test
    void relativeCoordinatesHaveToBeAllowed() {
        Parameter absolute = builder(ParameterType.BLOCK_POS).build();
        Parameter relative = builder(ParameterType.BLOCK_POS).relativeCoordinates().build();
        for (String text : List.of("~ ~-1 ~", "1 ~ 3", "^ ^ ^1.5")) {
            assertFalse(absolute.isValid(text), text);
            assertTrue(relative.isValid(text), text);
        }
        assertTrue(relative.isValid("1 2 3"));
        assertFalse(relative.isValid("^ ~ 1"));
    }

    @Test
    void choicesAcceptAliasesInEveryCase() {
        Parameter parameter = Parameter.builder("value", ParameterType.CHOICE).option("max", "maximum").build();
        for (String text : List.of("max", " MAX\n", "Maximum")) assertTrue(parameter.isValid(text), text);
        for (String text : List.of("m ax", "maxi", "min")) assertFalse(parameter.isValid(text), text);
    }

    @Test
    void ownValidatorsOnlySeeValidTexts() {
        Parameter even = builder(ParameterType.INTEGER).range(0.0D, 10.0D).validator(text -> (Integer.parseInt(text) % 2) == 0).build();
        assertTrue(even.isValid("4"));
        for (String text : List.of("5", "12", "x", "")) assertFalse(even.isValid(text), text);
    }

    @Test
    void checksValuesWithOtherTypes() {
        Parameter search = builder(ParameterType.TEXT).build();
        assertTrue(search.isValid("(a"));
        assertFalse(search.isValid("(a", ParameterType.REGEX));
        assertTrue(search.isValid("(a)", ParameterType.REGEX));
        assertTrue(search.isValid(" ", ParameterType.REGEX));
        Parameter limited = builder(ParameterType.TEXT).range(0.0D, 5.0D).build();
        assertFalse(limited.isValid("6", ParameterType.DECIMAL));
    }

    @Test
    void rejectsInvalidDefaultValues() {
        assertRejectsDefault(builder(ParameterType.INTEGER), "2.5");
        assertRejectsDefault(builder(ParameterType.INTEGER).range(0.0D, 5.0D), "6");
        assertRejectsDefault(builder(ParameterType.INTEGER), " ");
        assertRejectsDefault(builder(ParameterType.CHOICE), "unknown");
        assertRejectsDefault(builder(ParameterType.BLOCK_POS), "~ ~ ~");
        assertRejectsDefault(builder(ParameterType.TEXT).validator(text -> text.startsWith("#")), "a");
        // They stand for no default value
        for (ParameterType type : ParameterType.values()) assertEquals("", builder(type).defaultValue("").validator(text -> false).build().getDefaultValue());
    }

    private static void assertRejectsDefault(@NotNull Parameter.Builder builder, @NotNull String defaultValue) {
        assertThrows(IllegalArgumentException.class, () -> builder.defaultValue(defaultValue).build());
    }

    @NotNull
    private static Parameter.Builder builder(@NotNull ParameterType type) {
        Parameter.Builder builder = Parameter.builder("value", type);
        return switch (type) {
            case CHOICE -> builder.options("current", "max");
            case LOOKUP -> builder.lookup(LOOKUP);
            default -> builder;
        };
    }

    // Both have no default case, so new types need texts here

    @NotNull
    private static List<String> getValidTexts(@NotNull ParameterType type) {
        return switch (type) {
            case TEXT -> List.of("a", " ", "\n", "{\"placeholder\":\"x\"}");
            case BOOLEAN -> List.of("true", " FALSE ");
            case INTEGER -> List.of("5", "-0", " 1 000 ", "2147483647");
            case DECIMAL -> List.of("5", "-2.5", ".5", " 1e3");
            case CHOICE -> List.of("current", " MAX");
            case ELEMENT_ID, LOOKUP, FILE, FILE_OR_URL, SERVER_ADDRESS, ENTITY_SELECTOR, KEY_VALUE_LIST -> List.of("a", "/some/where:25565", "@s", "1:a,2:b");
            case URL -> List.of("https://example.com", " http://localhost:8080/a?b=c\n");
            case MATH_EXPRESSION -> List.of("5", " 2 * (3 + 4)^2 ", "sin(pi)", "1 / 0");
            case REGEX -> List.of("[a-z]+", "(a|b)", "a");
            case JSON_PATH -> List.of("$", "$.a.b[0]", "$..name", "$.a[?(@.b > 5)]");
            case NBT_PATH -> List.of("Health", "Inventory[0].id", "Inventory[{Slot:0b}]", "\"with space\".a");
            case BLOCK_POS -> List.of("1 2 3", " -1\t64   3 ");
        };
    }

    @NotNull
    private static List<String> getInvalidTexts(@NotNull ParameterType type) {
        return switch (type) {
            case TEXT, ELEMENT_ID, LOOKUP, FILE, FILE_OR_URL, SERVER_ADDRESS, ENTITY_SELECTOR, KEY_VALUE_LIST -> List.of();
            case BOOLEAN -> List.of("yes", "1");
            case INTEGER -> List.of("2.5", "5.0", "a", "NaN", "2147483648", "9223372036854775808");
            case DECIMAL -> List.of("2,5", "a", "NaN", "Infinity", "1e999");
            case CHOICE -> List.of("min", "current max");
            case URL -> List.of("example.com", "ftp://example.com", "https://", "C:/file.png");
            case MATH_EXPRESSION -> List.of("2 *", "(1", "x + 1", "sin");
            case REGEX -> List.of("(a", "[a", "*");
            case JSON_PATH -> List.of("$.", "$.a[?(", "$.a[1:", "a b");
            case NBT_PATH -> List.of("a..b", ".a", "a{b", "a[", "a b", " a");
            case BLOCK_POS -> List.of("1 2", "1 2 3 4", "1.5 2 3", "a b c", "1,2,3");
        };
    }

}
