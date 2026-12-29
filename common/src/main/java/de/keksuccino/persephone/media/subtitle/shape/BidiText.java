package de.keksuccino.persephone.media.subtitle.shape;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds out which parts of a text get read from right to left, with the Unicode Bidirectional Algorithm (UAX #9), and which script its characters have. {@link TextShaper} needs both, because a run
 * must have only one direction and one script. The order of the steps:
 * <ol>
 *     <li>{@link #resolveScripts(int[], int, int, Character.UnicodeScript[])} and {@link #getLevels(int[], int, int, boolean, boolean, byte[])} for complete paragraphs, before the text gets shaped.
 *     Never split a paragraph into its lines before that, because the text behind a line break can decide about the direction of the text before it.</li>
 *     <li>Then the runs get shaped, and the line breaks can be found.</li>
 *     <li>{@link #reorder(int[], int, int, int, byte[], int[])} for every single line, because only the characters of the same line change their places.</li>
 * </ol>
 *
 * Text without anything from right to left only needs the scripts, see {@link #hasRightToLeft(int[], int, int)}. The static methods are thread-safe, but the objects aren't.
 */
public final class BidiText {

    /** No character before this one gets read from right to left. */
    private static final int FIRST_RIGHT_TO_LEFT = 0x590;

    private final BidiParagraph paragraph = new BidiParagraph();

    /**
     * If any character could make a part of the text go from right to left. Without one, all levels are 0 and the visual order is the logical one, so nothing else of this class is needed, apart from
     * the scripts.
     */
    public static boolean hasRightToLeft(int @NotNull [] codepoints, int start, int end) {
        for (int i = start; i < end; i++) {
            if (codepoints[i] >= FIRST_RIGHT_TO_LEFT && BidiParagraph.raisesLevel(codepoints[i])) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the script of every character. Punctuation, spaces, marks and everything else that is common to many scripts gets the one of the text before it, or of the text behind it at the start.
     *
     * @param target Uses the same indices as the text.
     */
    public static void resolveScripts(int @NotNull [] codepoints, int start, int end, Character.UnicodeScript @NotNull [] target) {
        // Unassigned characters have the script UNKNOWN. They keep it, but don't pass it on
        Character.UnicodeScript last = Character.UnicodeScript.UNKNOWN;
        int unresolved = start;
        for (int i = start; i < end; i++) {
            Character.UnicodeScript script = getScript(codepoints[i]);
            if (script != Character.UnicodeScript.COMMON && script != Character.UnicodeScript.INHERITED) {
                if (last == Character.UnicodeScript.UNKNOWN && script != Character.UnicodeScript.UNKNOWN) {
                    fillCommon(target, unresolved, i, script);
                }
                last = script;
                unresolved = i + 1;
            } else if (last != Character.UnicodeScript.UNKNOWN) {
                script = last;
            }
            target[i] = script;
        }
    }

    /**
     * Gives the characters in front of the first real script its value.
     */
    private static void fillCommon(Character.UnicodeScript[] target, int start, int end, Character.UnicodeScript script) {
        for (int i = end - 1; i >= start; i--) {
            target[i] = script;
        }
    }

    private static Character.UnicodeScript getScript(int codepoint) {
        // The most common characters don't need the search
        if (codepoint < 0x80) {
            int letter = codepoint | 0x20;
            return (letter >= 'a' && letter <= 'z') ? Character.UnicodeScript.LATIN : Character.UnicodeScript.COMMON;
        }
        return Character.isValidCodePoint(codepoint) ? Character.UnicodeScript.of(codepoint) : Character.UnicodeScript.UNKNOWN;
    }

    /**
     * Finds the level of every character of a paragraph. Characters with an even level get read from left to right, the ones with an odd level from right to left. Higher levels are parts inside of
     * other parts, like a number in a Hebrew sentence. Neighbors with the same level belong to the same run.
     *
     * @param automatic If the first letter decides about the direction of the paragraph. Otherwise it's left to right, and also if there are no letters.
     * @param brackets If both brackets of a pair get the same direction, as the current version of the algorithm wants it (rule N0). Otherwise, they are like any other punctuation, so each of them
     * can end up with another direction.
     * @param levels Gets the levels. Uses the same indices as the text.
     * @return The level of the paragraph, 0 for left to right and 1 for right to left.
     */
    public int getLevels(int @NotNull [] codepoints, int start, int end, boolean automatic, boolean brackets, byte @NotNull [] levels) {
        if (!hasRightToLeft(codepoints, start, end)) {
            Arrays.fill(levels, start, end, (byte) 0);
            return 0;
        }
        return this.paragraph.getLevels(codepoints, start, end, automatic, brackets, levels);
    }

    /**
     * Finds the order of the characters of one line from left to right (rules L1 and L2). The line must not cross the end of a paragraph.
     *
     * @param paragraphLevel The result of {@link #getLevels(int[], int, int, boolean, boolean, byte[])}. Spaces at the end of the line get this level.
     * @param levels The levels that the same method found. They get changed at the end of the line, so use a copy if you need them again, for example for other line breaks.
     * @param order Gets the index of the first character from the left at start, of the second one behind it, and so on up to end.
     */
    public static void reorder(int @NotNull [] codepoints, int start, int end, int paragraphLevel, byte @NotNull [] levels, int @NotNull [] order) {
        for (int i = end - 1; i >= start && BidiParagraph.isTrailing(codepoints[i]); i--) {
            levels[i] = (byte) paragraphLevel;
        }
        int highest = 0;
        for (int i = start; i < end; i++) {
            order[i] = i;
            highest = Math.max(highest, levels[i]);
        }
        // Reverses everything with at least a certain level, starting with the highest one. The levels stay in the logical order, which works because the parts of a level contain the ones of all higher levels
        for (int level = highest; level > 0; level--) {
            for (int i = start; i < end; i++) {
                if (levels[i] >= level) {
                    int first = i;
                    while (i < end && levels[i] >= level) {
                        i++;
                    }
                    for (int left = first, right = i - 1; left < right; left++, right--) {
                        int swapped = order[left];
                        order[left] = order[right];
                        order[right] = swapped;
                    }
                }
            }
        }
    }

}
