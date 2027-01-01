package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholders;
import de.keksuccino.persephone.registry.Availability;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.stream.Collectors;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceholderCheckerTest {

    private static final String IDENTIFIER = "checker_test_parameters";
    private static final String REGEX_IDENTIFIER = "checker_test_regex";

    @BeforeAll
    static void registerPlaceholder() {
        PlaceholderRegistry.register("persephone_test", SimplePlaceholder.builder(IDENTIFIER, Availability.EVERYWHERE, dps -> "")
                .parameter(Parameter.builder("count", ParameterType.INTEGER).legacyNames("amount").range(1, 10).build())
                .parameter(Parameter.builder("flag", ParameterType.BOOLEAN).defaultValue("false").optional().build())
                .parameter(Parameter.builder("mode", ParameterType.CHOICE).option("simple", "easy").options("extended").defaultValue("simple").optional().build())
                .parameter(Parameter.builder("detail", ParameterType.DECIMAL).onlyWhen("mode", "extended").build())
                .parameter(Parameter.builder("search", ParameterType.TEXT).typeWhen("flag", "true", ParameterType.REGEX).defaultValue("x").optional().build())
                .build());
        PlaceholderRegistry.register("persephone_test", SimplePlaceholder.builder(REGEX_IDENTIFIER, Availability.EVERYWHERE, dps -> "")
                .parameter(Parameter.builder("splitter", ParameterType.REGEX).defaultValue(" ").build())
                .parameter(Parameter.builder("search", ParameterType.TEXT).typeWhen("mode", "regex", ParameterType.REGEX).defaultValue("x").optional().build())
                .parameter(Parameter.builder("mode", ParameterType.CHOICE).options("regex", "text").defaultValue("regex").optional().build())
                .build());
    }

    /**
     * @param parameters Without quotes and braces, for example {@code count=5;flag=true}.
     */
    @NotNull
    private static String placeholder(@NotNull String parameters) {
        return DeserializedPlaceholderString.of(IDENTIFIER, parameters.isEmpty() ? new String[0] : parameters.split("[=;]", -1)).toString();
    }

    /**
     * @return What {@link #describe} returns for every problem.
     */
    @NotNull
    private static String findProblems(@NotNull String text) {
        return PlaceholderParser.findProblems(text).stream().map(problem -> describe(text, problem)).collect(Collectors.joining(", "));
    }

    /**
     * @return For example {@code count is missing} or {@code count=abc}, with the text that the problem points to.
     */
    @NotNull
    private static String describe(@NotNull String text, @NotNull PlaceholderProblem problem) {
        String affected = text.substring(problem.start(), problem.end());
        return switch (problem.type()) {
            case MISSING_PARAMETER -> problem.parameterName() + (PlaceholderParser.findPlaceholders(affected).getFirst().placeholderString.equals(affected) ? " is missing" : " has a wrong position: " + affected);
            case INVALID_PARAMETER -> problem.parameterName() + "=" + affected;
            default -> problem.toString();
        };
    }

    @Test
    void validTextsHaveNoProblems() {
        assertTrue(PlaceholderParser.findProblems(null).isEmpty());
        assertTrue(PlaceholderParser.findProblems("Just { text } with \"quotes\" and $$variable").isEmpty());
        assertTrue(PlaceholderParser.findProblems("a " + join(echo("b"), "{\"some\":\"json\"}") + " c " + echo("")).isEmpty());
    }

    @Test
    void problemsPointToTheirPlaceEvenInValues() {
        String unknown = "{\"placeholder\":\"checker_test_unknown\"}";
        String missingValue = "{\"placeholder\":\"" + TestPlaceholders.joinIdentifier() + "\",\"values\":{\"first\":\"x\"}}";
        String text = "a " + join(echo(unknown), missingValue) + " b {\"placeholder\":\"\"} c";
        List<PlaceholderProblem> problems = PlaceholderParser.findProblems(text);

        assertEquals(3, problems.size());
        assertProblem(problems.get(0), PlaceholderProblem.Type.UNKNOWN_PLACEHOLDER, text, unknown);
        assertEquals("checker_test_unknown", problems.get(0).identifier());
        assertProblem(problems.get(1), PlaceholderProblem.Type.MISSING_PARAMETER, text, missingValue);
        assertEquals(TestPlaceholders.joinIdentifier(), problems.get(1).identifier());
        assertEquals("second", problems.get(1).parameterName());
        assertProblem(problems.get(2), PlaceholderProblem.Type.MISSING_IDENTIFIER, text, "{\"placeholder\":\"\"}");
    }

    @ParameterizedTest
    @CsvSource(emptyValue = "", value = {
            "'', count is missing",
            "count=, count is missing",
            "count= , count is missing",
            "count=5, ''",
            "count=5;mode=extended, detail is missing",
            "count=5;mode=EXTENDED;detail=, detail is missing",
            "count=5;mode=extended;detail=0.5, ''",
            "count=5;mode=simple;detail=, ''",
            "count=5;mode=easy, ''",
            "count=5;flag=;mode=;search=, ''",
            "mode=extended, 'count is missing, detail is missing'"
    })
    void onlyNeededParametersAreMissing(String parameters, String expected) {
        assertEquals(expected, findProblems("a " + echo(placeholder(parameters)) + " b"));
    }

    @ParameterizedTest
    @CsvSource(emptyValue = "", value = {
            "count=abc, count=abc",
            "count=0, count=0",
            "count=11, count=11",
            "count=5.5, count=5.5",
            "count= 1 0 , ''",
            "count=5.0, count=5.0",
            "count=5;flag=maybe, flag=maybe",
            "count=5;flag= TRUE , ''",
            "count=5;mode=other, mode=other",
            "count=5;mode= Easy , ''",
            "count=5;mode=extended;detail=1x, detail=1x",
            "count=5;mode=simple;detail=1x, ''",
            "count=5;mode=other;detail=1x, mode=other",
            "count=x;flag=y;mode=z, 'count=x, flag=y, mode=z'"
    })
    void invalidValuesGetReportedAtTheirPlace(String parameters, String expected) {
        assertEquals(expected, findProblems("a " + echo("abc 0 11 " + placeholder(parameters)) + " b"));
    }

    @ParameterizedTest
    @CsvSource(emptyValue = "", value = {
            "flag=true;search=(, search=(",
            "flag=True;search=(, search=(",
            "flag=true;search=a+, ''",
            "flag=false;search=(, ''",
            "search=(, ''",
            "flag=$$variable;search=(, ''"
    })
    void theTypeOfAParameterCanDependOnAnotherOne(String parameters, String expected) {
        assertEquals(expected, findProblems(placeholder("count=5;" + parameters)));
    }

    @Test
    void regularExpressionsCanBeSpaces() {
        for (String regex : new String[]{" ", "\t", ""}) assertEquals("", findProblems(DeserializedPlaceholderString.of(REGEX_IDENTIFIER, "splitter", regex).toString()));
        assertEquals("splitter is missing", findProblems(DeserializedPlaceholderString.of(REGEX_IDENTIFIER).toString()));
    }

    /**
     * Without a known mode, its default value would turn the search into a regular expression.
     */
    @Test
    void unknownValuesNeverDecideTheType() {
        assertEquals("search=(", findProblems(DeserializedPlaceholderString.of(REGEX_IDENTIFIER, "splitter", "a", "search", "(").toString()));
        for (String mode : List.of("$$mode", echo("text"))) assertEquals("", findProblems(DeserializedPlaceholderString.of(REGEX_IDENTIFIER, "splitter", "a", "search", "(", "mode", mode).toString()));
    }

    @Test
    void valuesGetCheckedTheWayPlaceholdersGetThem() {
        String text = placeholder("count=five");
        assertEquals("count=five", findProblems(text));
        long processor = PlaceholderParser.addParsingProcessor(PlaceholderParser.ParsingProcessorTiming.BEFORE_REPLACING_PLACEHOLDERS, value -> value.replace("five", "5"));
        try {
            assertEquals("", findProblems(text));
        } finally {
            PlaceholderParser.removeParsingProcessor(processor);
        }
    }

    @Test
    void searchedTextsOnlyHaveToBeRegularExpressionsIfThatIsTurnedOn() {
        BuiltInPlaceholders.register();
        String text = "{\"placeholder\":\"replace_text\",\"values\":{\"text\":\"a\",\"use_regex\":\"%s\",\"search\":\"(\"}}";
        assertEquals("search=(", findProblems(text.formatted("true")));
        assertEquals("", findProblems(text.formatted("false")));
        assertEquals("", findProblems(text.formatted(echo("true"))));
    }

    /**
     * Nobody knows what they return.
     */
    @ParameterizedTest
    @ValueSource(strings = {"$$count", "1$$count", "%s", "x%s"})
    void valuesWithPlaceholdersAndVariablesAreNeverInvalid(String value) {
        String unknown = value.formatted(echo("abc"));
        assertEquals("", findProblems(DeserializedPlaceholderString.of(IDENTIFIER, "count", unknown, "flag", unknown, "mode", unknown, "detail", "abc").toString()));
        assertEquals("", findProblems(DeserializedPlaceholderString.of(IDENTIFIER, "count", "5", "mode", "extended", "detail", unknown).toString()));
    }

    @Test
    void problemsInValuesOfInvalidParametersGetFoundToo() {
        assertEquals("count is missing, flag=x", findProblems(DeserializedPlaceholderString.of(IDENTIFIER, "count", placeholder(""), "flag", "x").toString()));
    }

    @Test
    void legacyNamesGetReportedWithTheRealName() {
        assertEquals("count=abc", findProblems(placeholder("amount=abc")));
        assertEquals("", findProblems(placeholder("amount=5")));
        assertEquals("", findProblems(placeholder("amount=abc;count=5")));
        assertEquals("count=abc", findProblems(placeholder("count=abc;amount=5")));
    }

    @Test
    void placeholdersWithoutEndGetFoundBetweenTheOtherOnes() {
        String start = "{ \"placeholder\" : \"";
        String text = start + "a " + echo("x") + " " + start + "b\"";
        List<PlaceholderProblem> problems = PlaceholderParser.findProblems(text);

        assertEquals(List.of(PlaceholderProblem.Type.MISSING_END, PlaceholderProblem.Type.MISSING_END), problems.stream().map(PlaceholderProblem::type).toList());
        assertEquals(List.of(0, text.lastIndexOf(start)), problems.stream().map(PlaceholderProblem::start).toList());
        assertProblem(problems.get(0), PlaceholderProblem.Type.MISSING_END, text, start);
    }

    @Test
    void textsThatAreTooLongDontGetChecked() {
        String text = "{\"placeholder\":\"\"}" + "x".repeat(PlaceholderParser.MAX_TEXT_LENGTH);
        assertEquals(List.of(new PlaceholderProblem(PlaceholderProblem.Type.TEXT_TOO_LONG, 0, text.length(), null, null)), PlaceholderParser.findProblems(text));
    }

    private static void assertProblem(@NotNull PlaceholderProblem problem, @NotNull PlaceholderProblem.Type type, @NotNull String text, @NotNull String affected) {
        assertEquals(type, problem.type());
        assertEquals(affected, text.substring(problem.start(), problem.end()));
    }

}
