package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.Glyph.LineBreak;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.text.BreakIterator;
import java.util.Locale;

/**
 * Splits the text of an event into lines and finds the spaces at their ends that don't count. Needs the positions of the glyphs as if everything were one long line.<br><br>
 *
 * A line gets filled until the next word doesn't fit anymore. After that, words move from the ends of lines to the starts of the next ones as long as that makes neighboring lines more similar in length.
 */
final class LineBreaker {

    /** Fills every line as much as possible. */
    private static final int WRAP_GREEDY = 1;
    /** Only breaks lines where the script says it. */
    private static final int WRAP_NEVER = 2;

    /** For every character, if a line can end after it. Null if that's only possible after spaces. */
    private boolean @Nullable [] possibleEnds;

    /**
     * Sets {@link Glyph#lineBreak}, {@link Glyph#hidden} and {@link Glyph#trimmed}, and starts new segments at the starts of lines.
     *
     * @param maxWidth In pixels.
     * @param wrapStyle See {@link de.keksuccino.persephone.media.subtitle.ass.script.AssLine#getWrapStyle()}.
     * @param unicode If lines can also be broken in the middle of text without spaces, like Chinese and Japanese. Otherwise only after spaces.
     */
    void breakLines(@NotNull ShapedLine line, double maxWidth, int wrapStyle, boolean unicode) {
        this.possibleEnds = unicode ? findPossibleEnds(line) : null;
        this.fillLines(line, maxWidth, wrapStyle);
        if (wrapStyle != WRAP_GREEDY) {
            while (this.balanceLines(line)) {
                // Line breaks only move towards the start of the text, so this always ends
            }
        }
        trimSpaces(line);
    }

    private static boolean @NotNull [] findPossibleEnds(@NotNull ShapedLine line) {
        boolean[] ends = new boolean[line.length];
        BreakIterator iterator = BreakIterator.getLineInstance(Locale.ROOT);
        String text = new String(line.characters, 0, line.length);
        iterator.setText(text);
        int character = 0;
        int position = 0;
        for (int end = iterator.next(); end != BreakIterator.DONE; end = iterator.next()) {
            while (position < end) position += Character.charCount(line.characters[character++]);
            ends[character - 1] = true;
        }
        return ends;
    }

    private boolean canEndAfter(@NotNull ShapedLine line, int index) {
        return (this.possibleEnds != null) ? this.possibleEnds[index] : (line.characters[index] == ' ');
    }

    private void fillLines(@NotNull ShapedLine line, double maxWidth, int wrapStyle) {
        Glyph[] glyphs = line.glyphs;
        int start = 0;
        int possibleEnd = -1;
        for (int i = 0; i < line.length; i++) {
            int end = -1;
            LineBreak type = LineBreak.NONE;
            if (line.characters[i] == '\n') {
                type = LineBreak.HARD;
                end = i;
            } else if ((line.characters[i] != ' ') && (wrapStyle != WRAP_NEVER) && (getWidth(line, start, i) >= maxWidth)) {
                type = LineBreak.SOFT;
                end = possibleEnd;
            }
            if (this.canEndAfter(line, i)) possibleEnd = i;
            if ((end >= 0) && ((end + 1) < line.length)) {
                start = end + 1;
                glyphs[start].lineBreak = type;
                possibleEnd = -1;
            }
        }
    }

    /**
     * The width from the visible left edge of a character to the visible right edge of another one, in pixels.
     */
    private static double getWidth(@NotNull ShapedLine line, int first, int last) {
        Glyph left = line.glyphs[first];
        Glyph right = line.glyphs[last];
        return ((right.right + right.x) / 64.0) - ((left.left + left.x) / 64.0);
    }

    /**
     * Goes through all pairs of lines once and moves the last word of the first one into the second one where that helps.
     *
     * @return If something has changed.
     */
    private boolean balanceLines(@NotNull ShapedLine line) {
        Glyph[] glyphs = line.glyphs;
        boolean changed = false;
        int first = -1;
        int second = -1;
        int end = 0;
        for (int i = 0; i <= line.length; i++) {
            if ((i < line.length) && (glyphs[i].lineBreak == LineBreak.NONE)) continue;
            first = second;
            second = end;
            end = i;
            if ((first < 0) || (glyphs[second].lineBreak != LineBreak.SOFT)) continue;
            int newStart = this.findLastWord(line, first, second);
            if (newStart == first) continue;
            double difference = Math.abs(getWidth(line, first, skipSpaces(line, first, second - 1)) - getWidth(line, second, skipSpaces(line, second, end - 1)));
            double newDifference = Math.abs(getWidth(line, first, skipSpaces(line, first, newStart - 1)) - getWidth(line, newStart, skipSpaces(line, second, end - 1)));
            if (newDifference < difference) {
                glyphs[newStart].lineBreak = LineBreak.SOFT;
                glyphs[second].lineBreak = LineBreak.NONE;
                second = newStart;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Goes back from a character over all spaces.
     */
    private static int skipSpaces(@NotNull ShapedLine line, int start, int index) {
        while ((index > start) && (line.characters[index] == ' ')) index--;
        return index;
    }

    /**
     * @return Where the last word of a line starts, or the start of the line if it only has one.
     */
    private int findLastWord(@NotNull ShapedLine line, int start, int nextStart) {
        int index = skipSpaces(line, start, nextStart - 1);
        while ((index > start) && !this.canEndAfter(line, index - 1)) index--;
        return index;
    }

    /**
     * Hides spaces and line breaks at the start and the end of every line.
     */
    private static void trimSpaces(@NotNull ShapedLine line) {
        Glyph[] glyphs = line.glyphs;
        int length = line.length;
        if (length == 0) return;
        trimBackward(line, length - 1);
        int visible = trimForward(line, 0);
        if (visible < length) glyphs[visible].startsSegment = true;
        for (int i = 0; i < length; i++) {
            if (glyphs[i].lineBreak == LineBreak.NONE) continue;
            trimBackward(line, i - 1);
            int start = i;
            if (glyphs[i].isSpace()) {
                trim(glyphs[i]);
                start = trimForward(line, i + 1);
                i = start - 1;
            }
            if (start < length) glyphs[start].startsSegment = true;
        }
    }

    /**
     * Never reaches the first character, because that one gets handled as the start of a line.
     */
    private static void trimBackward(@NotNull ShapedLine line, int index) {
        while ((index > 0) && isLooseSpace(line.glyphs[index])) trim(line.glyphs[index--]);
    }

    /**
     * @return The first character that isn't trimmed.
     */
    private static int trimForward(@NotNull ShapedLine line, int index) {
        while ((index < line.length) && isLooseSpace(line.glyphs[index])) trim(line.glyphs[index++]);
        return index;
    }

    private static boolean isLooseSpace(@NotNull Glyph glyph) {
        return glyph.isSpace() && (glyph.lineBreak == LineBreak.NONE);
    }

    private static void trim(@NotNull Glyph glyph) {
        glyph.hidden = true;
        glyph.trimmed = true;
    }

}
