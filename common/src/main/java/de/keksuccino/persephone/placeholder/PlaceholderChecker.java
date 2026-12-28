package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds problems in texts with placeholders, see {@link PlaceholderParser#findProblems(String)}. Uses the same scanner and value parser as real parses, so it finds the same placeholders.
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
        // Problems of a placeholder get found after the ones of its values
        problems.sort(Comparator.comparingInt(PlaceholderProblem::start));
        return problems;
    }

    /**
     * @param offset Where the text starts in the whole text, because this also checks the values of placeholders.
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
        List<String> valueNames = PlaceholderRegistry.getValueNames(placeholder);
        Set<String> foundValues = new HashSet<>();
        parsed.forEachValue(valueNames, (name, valueStart, valueEnd) -> {
            foundValues.add(name);
            checkText(parsed.placeholderString.substring(valueStart, valueEnd), offset + valueStart, problems);
        });
        for (String name : valueNames) {
            if (!foundValues.contains(name)) problems.add(new PlaceholderProblem(PlaceholderProblem.Type.MISSING_VALUE, offset, end, identifier, name));
        }
    }

}
