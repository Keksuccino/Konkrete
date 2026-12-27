package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Finds out how similar texts are, for example to suggest the right name after a typo. Use a {@link SearchQuery} to search in longer texts.
 */
public final class TextSimilarity {

    private TextSimilarity() {
    }

    /**
     * Counts how many typos are between the texts. A typo is a missing, additional or wrong character, or two swapped neighbors.
     * Compares every character of one text with every character of the other one, so it is made for names, not for whole documents.
     *
     * @return 0 if the texts are the same, and never more than the length of the longer one.
     */
    public static int getDistance(@NotNull String first, @NotNull String second) {
        return getDistance(first, second, false);
    }

    /**
     * @return How similar the texts are, from 0 (completely different) to 1 (the same). Ignores case and accents.
     */
    public static double getSimilarity(@NotNull String first, @NotNull String second) {
        String normalizedFirst = normalize(first);
        String normalizedSecond = normalize(second);
        int maxLength = Math.max(normalizedFirst.length(), normalizedSecond.length());
        return (maxLength > 0) ? (1.0D - ((double) getDistance(normalizedFirst, normalizedSecond) / maxLength)) : 1.0D;
    }

    /**
     * Finds the text somebody most likely meant, for messages like "Unknown command 'relaod'. Did you mean 'reload'?". Ignores case and accents.
     *
     * @return The most similar candidate, or NULL if none of them is similar enough. That means that more than a third of the characters is wrong.
     */
    @Nullable
    public static String findClosest(@NotNull String text, @NotNull Iterable<String> candidates) {
        String normalizedText = normalize(text);
        String closest = null;
        double closestShare = 0.0D;
        for (String candidate : candidates) {
            String normalizedCandidate = normalize(candidate);
            int distance = getDistance(normalizedText, normalizedCandidate);
            int maxLength = Math.max(normalizedText.length(), normalizedCandidate.length());
            if (((long) distance * 3L) > maxLength) continue;
            if (candidate.equals(text)) return candidate;
            double share = (double) distance / maxLength;
            if ((closest == null) || (share < closestShare)) {
                closest = candidate;
                closestShare = share;
            }
        }
        return closest;
    }

    /**
     * Removes everything that shouldn't matter for comparing text that people type.
     */
    @NotNull
    static String normalize(@NotNull String text) {
        if (TextCleaner.isAscii(text)) return text.toLowerCase(Locale.ROOT);
        // The same letter can be saved as one character or as multiple ones, and the Greek sigma has a different form at the end of words
        String composed = Normalizer.normalize(TextCleaner.removeAccents(text), Normalizer.Form.NFC);
        return composed.replace('Σ', 'σ').toLowerCase(Locale.ROOT).replace('ς', 'σ');
    }

    /**
     * Uses the "optimal string alignment" algorithm, which goes through a table with one row per character of the first text and one column per character of the second one.
     * Every row only needs the two rows before it.
     *
     * @param prefix If the first text can also match only the start of the second one, for words that aren't completely typed yet.
     */
    static int getDistance(@NotNull String first, @NotNull String second, boolean prefix) {
        int start = 0;
        int firstEnd = first.length();
        int secondEnd = second.length();
        // Equal parts at the start and end never change the result, and most compared texts are nearly the same
        while ((start < firstEnd) && (start < secondEnd) && (first.charAt(start) == second.charAt(start))) start++;
        while (!prefix && (firstEnd > start) && (secondEnd > start) && (first.charAt(firstEnd - 1) == second.charAt(secondEnd - 1))) {
            firstEnd--;
            secondEnd--;
        }
        int rows = firstEnd - start;
        int columns = secondEnd - start;
        int[] beforePrevious = new int[columns + 1];
        int[] previous = new int[columns + 1];
        int[] current = new int[columns + 1];
        for (int column = 0; column <= columns; column++) current[column] = column;
        for (int row = 1; row <= rows; row++) {
            int[] reused = beforePrevious;
            beforePrevious = previous;
            previous = current;
            current = reused;
            current[0] = row;
            char firstCharacter = first.charAt(start + row - 1);
            for (int column = 1; column <= columns; column++) {
                char secondCharacter = second.charAt(start + column - 1);
                int distance = previous[column - 1] + ((firstCharacter == secondCharacter) ? 0 : 1);
                distance = Math.min(distance, Math.min(previous[column], current[column - 1]) + 1);
                boolean swapped = (row > 1) && (column > 1) && (firstCharacter == second.charAt(start + column - 2)) && (first.charAt(start + row - 2) == secondCharacter);
                current[column] = swapped ? Math.min(distance, beforePrevious[column - 2] + 1) : distance;
            }
        }
        if (!prefix) return current[columns];
        int shortest = current[0];
        for (int distance : current) shortest = Math.min(shortest, distance);
        return shortest;
    }

}
