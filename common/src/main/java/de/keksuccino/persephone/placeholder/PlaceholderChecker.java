package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterList;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Finds problems in texts with placeholders, see {@link PlaceholderParser#findProblems(String)}. Uses the same scanner and parameter parser as real parses, so it finds the same placeholders.
 */
final class PlaceholderChecker {

    private PlaceholderChecker() {
    }

    @NotNull
    static List<PlaceholderProblem> findProblems(@NotNull String text) {
        List<PlaceholderProblem> problems = new ArrayList<>();
        if (PlaceholderParser.isTooLongToParse(text)) {
            problems.add(new PlaceholderProblem(PlaceholderProblem.Type.TEXT_TOO_LONG, 0, text.length(), null, null));
            return problems;
        }
        checkText(text, 0, problems);
        // Problems of a placeholder get found after the ones in its parameters
        problems.sort(Comparator.comparingInt(PlaceholderProblem::start));
        return problems;
    }

    /**
     * @param offset Where the text starts in the whole text, because this also checks the parameters of placeholders.
     */
    private static void checkText(@NotNull String text, int offset, @NotNull List<PlaceholderProblem> problems) {
        int checkedUntil = 0;
        for (ParsedPlaceholder placeholder : PlaceholderParser.findPlaceholders(text)) {
            checkStartsWithoutEnd(text, checkedUntil, placeholder.startIndex, offset, problems);
            checkPlaceholder(placeholder, offset + placeholder.startIndex, problems);
            checkedUntil = placeholder.endIndex;
        }
        checkStartsWithoutEnd(text, checkedUntil, text.length(), offset, problems);
    }

    /**
     * Every start between two found placeholders has no end, otherwise it would have been found as well.
     */
    private static void checkStartsWithoutEnd(@NotNull String text, int from, int to, int offset, @NotNull List<PlaceholderProblem> problems) {
        int start = PlaceholderScanner.findPlaceholderStart(text, from);
        while ((start >= 0) && (start < to)) {
            int identifierStart = PlaceholderScanner.matchPlaceholderStart(text, start);
            problems.add(new PlaceholderProblem(PlaceholderProblem.Type.MISSING_END, offset + start, offset + identifierStart, null, null));
            start = PlaceholderScanner.findPlaceholderStart(text, identifierStart);
        }
    }

    private static void checkPlaceholder(@NotNull ParsedPlaceholder parsed, int offset, @NotNull List<PlaceholderProblem> problems) {
        int end = offset + parsed.placeholderString.length();
        String identifier = parsed.getIdentifier();
        if (identifier == null) {
            problems.add(new PlaceholderProblem(PlaceholderProblem.Type.MISSING_IDENTIFIER, offset, end, null, null));
            return;
        }
        Placeholder placeholder = parsed.getPlaceholder();
        if (placeholder == null) {
            problems.add(new PlaceholderProblem(PlaceholderProblem.Type.UNKNOWN_PLACEHOLDER, offset, end, identifier, null));
            return;
        }
        if (placeholder.isClientOnly() && !MainThread.isClient()) problems.add(new PlaceholderProblem(PlaceholderProblem.Type.CLIENT_ONLY, offset, end, identifier, null));
        checkParameters(parsed, PlaceholderRegistry.getParameters(placeholder), offset, problems);
    }

    private static void checkParameters(@NotNull ParsedPlaceholder parsed, @NotNull ParameterList parameters, int offset, @NotNull List<PlaceholderProblem> problems) {
        // Placeholders get their values after these processors
        ParsingProcessorRegistry.Snapshot processors = ParsingProcessorRegistry.snapshot();
        ParameterValues values = new ParameterValues();
        Map<String, PlaceholderParameterParser.Position> positions = parsed.getParameterPositions(parameters);
        positions.forEach((name, position) -> {
            String value = position.cut(parsed.placeholderString);
            values.params.put(name, value);
            checkText(value, offset + position.start(), problems);
        });
        for (Parameter parameter : parameters) {
            // There should never be a wrong problem, so this leaves out everything that depends on an unknown value
            if (dependsOnUnknownValue(parameter, values) || !parameters.isUsed(parameter, values)) continue;
            String name = parameter.getName();
            String value = values.getValue(parameter);
            // Nobody knows what placeholders and variables return
            if ((value != null) && PlaceholderParser.containsPlaceholders(value)) continue;
            ParameterType type = parameters.getType(parameter, values);
            if (parameter.isMissing(value, type)) {
                if (!parameter.isOptional()) problems.add(new PlaceholderProblem(PlaceholderProblem.Type.MISSING_PARAMETER, offset, offset + parsed.placeholderString.length(), parsed.getIdentifier(), name));
            } else if (!parameter.isValid(processors.processBeforeReplacement(value), type)) {
                PlaceholderParameterParser.Position position = positions.get(name);
                problems.add(new PlaceholderProblem(PlaceholderProblem.Type.INVALID_PARAMETER, offset + position.start(), offset + position.end(), parsed.getIdentifier(), name));
            }
        }
    }

    /**
     * Nobody knows if the parameter gets used and which type it has, as long as that depends on a value with placeholders.
     */
    private static boolean dependsOnUnknownValue(@NotNull Parameter parameter, @NotNull ParameterValues values) {
        for (String name : parameter.getDependencies()) {
            if (PlaceholderParser.containsPlaceholders(values.getValue(name))) return true;
        }
        return false;
    }

}
