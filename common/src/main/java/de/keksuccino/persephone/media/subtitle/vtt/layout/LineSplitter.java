package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.shape.LineBreaks;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.WhiteSpace;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds out where the lines of a cue start.<br><br>
 *
 * A line gets filled until the next word doesn't fit anymore. After that, all lines of a paragraph get about the same length ({@code text-wrap: balance}): they get as narrow as possible without needing another line. A word that is longer than a whole
 * line gets split anywhere ({@code overflow-wrap: break-word}).
 */
final class LineSplitter {

    /** Rounding errors must not wrap a line that fits exactly. */
    private static final double TOLERANCE = 0.01;
    /** Paragraphs with more lines don't get balanced, because it costs time and hardly makes a difference. */
    private static final int MAX_BALANCED_LINES = 10;
    /** How exact the width of balanced lines is, in pixels. */
    private static final double BALANCE_PRECISION = 1.0;

    private final LineBreaks breaks = new LineBreaks();
    private ShapedText text;
    private CueStyle[] styles;
    /** If a line can end after a character. Only filled if there is a line that is too long. */
    private boolean[] possibleEnds = {};
    private boolean endsKnown;

    /** The first character of every line. */
    int[] starts = new int[4];
    int count;
    /** If a word had to get split, or if a line is still too long. */
    private boolean overflows;

    /**
     * Splits a complete text. The result is in {@link #starts} and {@link #count}.
     *
     * @param width How long a line can be, in pixels.
     */
    void split(@NotNull ShapedText text, @NotNull CueStyle @NotNull [] styles, double width) {
        this.text = text;
        this.styles = styles;
        this.count = 0;
        this.endsKnown = false;
        int start = 0;
        for (int i = 0; i <= text.length; i++) {
            if ((i < text.length) && (text.content.characters[i] != InlineContent.LINE_BREAK)) continue;
            this.splitParagraph(start, i, width);
            start = i + 1;
        }
    }

    private void splitParagraph(int start, int end, double width) {
        int first = this.count;
        this.addLine(start);
        if ((start == end) || (this.getWidth(start, end) <= (width + TOLERANCE))) return;
        this.findPossibleEnds();
        this.fillLines(start, end, width, Integer.MAX_VALUE);
        int lines = this.count - first;
        if (this.overflows || (lines == 1) || (lines > MAX_BALANCED_LINES)) return;
        // No word can be wider than the narrowest line, otherwise it would get split
        double low = Math.max(this.getLongestWord(start, end), this.getWidth(start, end) / lines);
        double high = width;
        while ((high - low) > BALANCE_PRECISION) {
            double middle = (low + high) / 2.0;
            this.count = first + 1;
            this.fillLines(start, end, middle, lines);
            if (((this.count - first) <= lines) && !this.overflows) {
                high = middle;
            } else {
                low = middle;
            }
        }
        this.count = first + 1;
        this.fillLines(start, end, high, Integer.MAX_VALUE);
    }

    private void addLine(int start) {
        if (this.count == this.starts.length) this.starts = Arrays.copyOf(this.starts, this.count * 2);
        this.starts[this.count++] = start;
    }

    @NotNull
    private WhiteSpace getWhiteSpace(int index) {
        return this.styles[this.text.content.getElement(index).getIndex()].whiteSpace;
    }

    /**
     * If a character is a space that needs no space at the end of a line.
     */
    private boolean isLooseSpace(int index) {
        return (this.text.content.characters[index] == ' ') && !this.getWhiteSpace(index).breaksSpaces();
    }

    /**
     * The width without the spaces at the end.
     */
    private double getWidth(int start, int end) {
        while ((end > start) && this.isLooseSpace(end - 1)) end--;
        return this.text.getWidth(start, end);
    }

    private void findPossibleEnds() {
        if (this.endsKnown) return;
        this.endsKnown = true;
        int length = this.text.length;
        if (this.possibleEnds.length < length) this.possibleEnds = new boolean[Math.max(length, this.possibleEnds.length * 2)];
        // The rules depend on the characters around the end of a line. For an object, these are the first and the last one in it, so there can be more characters than in the text.
        int[] characters = new int[length * 2];
        int[] lastCharacters = new int[length];
        int count = 0;
        for (int i = 0; i < length; i++) {
            InlineObject object = this.text.getObject(i);
            if ((object == null) || (object.text.length == 0)) {
                characters[count++] = this.text.content.characters[i];
            } else {
                characters[count++] = object.text.characters[0];
                if (object.text.length > 1) characters[count++] = object.text.characters[object.text.length - 1];
            }
            lastCharacters[i] = count - 1;
        }
        boolean[] ends = new boolean[count];
        this.breaks.find(characters, count, ends);
        for (int i = 0; i < length; i++) this.possibleEnds[i] = ends[lastCharacters[i]] && this.getWhiteSpace(i).wraps();
    }

    /**
     * @param maxLines Stops as soon as there are more lines than this.
     */
    private void fillLines(int start, int end, double width, int maxLines) {
        double[] positions = this.text.positions;
        double limit = width + TOLERANCE;
        this.overflows = false;
        int lineStart = start;
        int lastEnd = -1;
        int lines = 1;
        for (int i = start; i < end; i++) {
            while ((i > lineStart) && ((positions[i + 1] - positions[lineStart]) > limit) && !this.isLooseSpace(i)) {
                int next;
                if (lastEnd >= 0) {
                    next = lastEnd + 1;
                } else {
                    this.overflows = true;
                    next = this.getWhiteSpace(i).wraps() ? this.findClusterStart(lineStart, i) : lineStart;
                }
                if (next == lineStart) break;
                this.addLine(next);
                lineStart = next;
                lastEnd = -1;
                if (++lines > maxLines) return;
            }
            // The next line would start in the middle of a cluster otherwise
            if (this.possibleEnds[i] && ((i + 1) < end) && this.text.startsCluster[i + 1]) lastEnd = i;
        }
    }

    /**
     * Goes back to the start of a cluster. If it's the start of the line, the cluster stays where it is, although it's too long.
     */
    private int findClusterStart(int lineStart, int index) {
        while ((index > lineStart) && !this.text.startsCluster[index]) index--;
        return index;
    }

    private double getLongestWord(int start, int end) {
        double longest = 0.0;
        int wordStart = start;
        for (int i = start; i < end; i++) {
            if (!this.possibleEnds[i] && (i < (end - 1))) continue;
            longest = Math.max(longest, this.getWidth(wordStart, i + 1));
            wordStart = i + 1;
        }
        return longest;
    }

}
