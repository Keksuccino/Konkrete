package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.text.BreakIterator;
import java.util.Locale;

/**
 * Finds the places where text can get cut without destroying a visible character. Many emojis, flags and letters with accents consist of multiple {@code char}s.
 * Formatting codes of Minecraft count as one character too, because a cut code would show up as text, or make the character after it disappear.
 */
final class Graphemes {

    /** All characters below this one are visible characters on their own. The first ones that get combined with others are the accents that start here. */
    private static final char FIRST_COMBINING_CHARACTER = 0x300;

    private Graphemes() {
    }

    /**
     * @return The index, or the closest one before it where the text can get cut.
     */
    static int floor(@NotNull String text, int index) {
        if (index <= 0) return 0;
        if (index >= text.length()) return text.length();
        int boundary = index;
        if (!isSimpleBoundary(text, index)) {
            int start = findSimpleStart(text, index);
            // The character after the index is enough to know if this is a boundary, and it has two chars at most
            BreakIterator iterator = createIterator(text.substring(start, Math.min(text.length(), index + 2)));
            boundary = start + iterator.preceding((index - start) + 1);
        }
        while ((boundary > 0) && (text.charAt(boundary - 1) == FormattingCodes.PREFIX)) boundary--;
        return boundary;
    }

    /**
     * @return The index, or the closest one after it where the text can get cut.
     */
    static int ceil(@NotNull String text, int index) {
        if (index <= 0) return 0;
        int boundary = index;
        while (boundary < text.length()) {
            if (!isSimpleBoundary(text, boundary)) {
                int start = findSimpleStart(text, boundary);
                int end = boundary;
                while ((end < text.length()) && (text.charAt(end) >= FIRST_COMBINING_CHARACTER)) end++;
                BreakIterator iterator = createIterator(text.substring(start, Math.min(text.length(), end + 1)));
                boundary = start + iterator.following((boundary - start) - 1);
            }
            if (text.charAt(boundary - 1) != FormattingCodes.PREFIX) return boundary;
            boundary++;
        }
        return text.length();
    }

    /**
     * Covers nearly all cuts in normal text, because creating a {@link BreakIterator} is slow.
     */
    private static boolean isSimpleBoundary(@NotNull String text, int index) {
        char before = text.charAt(index - 1);
        char after = text.charAt(index);
        return (before < FIRST_COMBINING_CHARACTER) && (after < FIRST_COMBINING_CHARACTER) && ((before != '\r') || (after != '\n'));
    }

    /**
     * Finds the closest place before the index where a visible character starts for sure. Boundaries depend on what comes before them, for example flags consist of pairs.
     */
    private static int findSimpleStart(@NotNull String text, int index) {
        int start = index - 1;
        while ((start > 0) && (text.charAt(start) >= FIRST_COMBINING_CHARACTER)) start--;
        return start;
    }

    @NotNull
    private static BreakIterator createIterator(@NotNull String text) {
        BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        return iterator;
    }

}
