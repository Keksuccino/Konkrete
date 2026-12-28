package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static de.keksuccino.persephone.placeholder.TestPlaceholders.echo;
import static de.keksuccino.persephone.placeholder.TestPlaceholders.join;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceholderCheckerTest {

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
        assertProblem(problems.get(1), PlaceholderProblem.Type.MISSING_VALUE, text, missingValue);
        assertEquals(TestPlaceholders.joinIdentifier(), problems.get(1).identifier());
        assertEquals("second", problems.get(1).valueName());
        assertProblem(problems.get(2), PlaceholderProblem.Type.MISSING_IDENTIFIER, text, "{\"placeholder\":\"\"}");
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
