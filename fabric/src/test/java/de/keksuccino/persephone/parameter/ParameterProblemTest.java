package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests {@link ParameterList#findProblems}. Everything about placeholders is in {@code PlaceholderCheckerTest}.
 */
class ParameterProblemTest {

    private static final ParameterList PARAMETERS = ParameterList.of(List.of(
            Parameter.builder("counts", ParameterType.INTEGER).list().range(1.0D, 10.0D).build(),
            Parameter.builder("mode", ParameterType.CHOICE).options("simple", "extended").defaultValue("simple").optional().build(),
            Parameter.builder("detail", ParameterType.DECIMAL).onlyWhen("mode", "extended").build(),
            Parameter.builder("search", ParameterType.TEXT).typeWhen("mode", "extended", ParameterType.REGEX).lookupWhen("counts_mode", "a", ParameterLookups.ITEMS).optional().build(),
            Parameter.builder("counts_mode", ParameterType.TEXT).defaultValue("a").optional().build()
    ));

    /**
     * Values that start with a question mark are unknown.
     */
    @ParameterizedTest
    @CsvSource(emptyValue = "", value = {
            "'', counts MISSING",
            "'counts=,', counts MISSING",
            "'counts=1,10', ''",
            "'counts=1,11', counts INVALID",
            "counts=?, ''",
            "counts=x;mode=x;detail=x, 'counts INVALID, mode INVALID'",
            "counts=1;mode=extended, detail MISSING",
            "counts=1;mode=extended;detail=x;search=(, 'detail INVALID, search INVALID'",
            "counts=1;mode=simple;detail=x;search=(, ''",
            "counts=1;mode=?;detail=x;search=(, ''",
            // The lookup doesn't decide if the search is valid
            "counts=1;mode=extended;detail=1;search=(;counts_mode=?, search INVALID"
    })
    void findsMissingAndInvalidValues(String values, String expected) {
        assertEquals(expected, findProblems(values, UnaryOperator.identity()));
    }

    @Test
    void checksWhatTheCodeGetsInTheEnd() {
        UnaryOperator<String> processor = value -> value.replace("five", "5");
        assertEquals("counts INVALID", findProblems("counts=five", UnaryOperator.identity()));
        assertEquals("", findProblems("counts=five,1", processor));
        assertEquals("counts INVALID", findProblems("counts=fivefive", processor));
    }

    @NotNull
    private static String findProblems(@NotNull String values, @NotNull UnaryOperator<String> processor) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String value : values.split(";")) {
            int separator = value.indexOf('=');
            if (separator >= 0) map.put(value.substring(0, separator), value.substring(separator + 1));
        }
        return PARAMETERS.findProblems(new ParameterValues(map), value -> value.startsWith("?"), processor).stream().map(problem -> problem.parameter().getName() + " " + problem.type()).collect(Collectors.joining(", "));
    }

}
