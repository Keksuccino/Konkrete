package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;

/**
 * Finds out what somebody wanted to write, for messages like "Did you mean 'renderIcon'?".
 */
final class Spelling {

    private static final int MIN_ALLOWED_TYPOS = 2;

    private Spelling() {
    }

    /**
     * Returns a sentence with the closest word, which starts with a space. Empty if nothing is close.
     */
    @NotNull
    static String suggest(@NotNull String word, @NotNull Collection<String> words) {
        String closest = findClosest(word, words);
        return (closest != null) ? " Did you mean '" + closest + "'?" : "";
    }

    @Nullable
    private static String findClosest(@NotNull String word, @NotNull Collection<String> words) {
        String closest = null;
        // In long words, more can be wrong
        int fewestTypos = Math.max(MIN_ALLOWED_TYPOS, word.length() / 3) + 1;
        for (String other : words) {
            int typos = countTypos(word, other);
            if (typos >= fewestTypos) continue;
            fewestTypos = typos;
            closest = other;
        }
        return closest;
    }

    /**
     * Counts how many characters have to get added, removed or replaced to turn one word into the other one. Upper and lower case count as the same.
     */
    private static int countTypos(@NotNull String first, @NotNull String second) {
        int[] row = new int[second.length() + 1];
        for (int j = 0; j <= second.length(); j++) row[j] = j;
        for (int i = 1; i <= first.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= second.length(); j++) {
                int above = row[j];
                boolean same = Character.toLowerCase(first.charAt(i - 1)) == Character.toLowerCase(second.charAt(j - 1));
                row[j] = Math.min(Math.min(above, row[j - 1]) + 1, diagonal + (same ? 0 : 1));
                diagonal = above;
            }
        }
        return row[second.length()];
    }

}
