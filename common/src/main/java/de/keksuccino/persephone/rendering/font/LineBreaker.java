package de.keksuccino.persephone.rendering.font;

import com.ibm.icu.text.BreakIterator;
import com.ibm.icu.util.ULocale;
import de.keksuccino.persephone.media.subtitle.shape.LineBreaks;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.Character.UnicodeScript;
import java.util.Arrays;
import java.util.BitSet;

/**
 * Finds the places where text has to break to fit into a width. Lines break at spaces, between Chinese and Japanese characters, between the words of languages like Thai, or inside of a word if there is no other option.<br>
 * Next to Chinese and Japanese characters, {@link LineBreaks} knows if a line can really end there, because for example no line should start with a comma or a closing bracket. Everywhere else, only spaces count, so words with
 * hyphens and Korean words stay together.
 */
final class LineBreaker {

    /** Invisible, and only there to mark a place where a line can break. Mostly used by languages without spaces between their words. */
    private static final int ZERO_WIDTH_SPACE = 0x200B;
    private static final int FIRST_CJK_CHARACTER = 0x2E80;
    private static final int FIRST_THAI_CHARACTER = 0xE01;
    private static final int LAST_KHMER_CHARACTER = 0x19FF;
    private static final int FIRST_EXTENDED_BURMESE_CHARACTER = 0xA9E0;
    private static final int LAST_EXTENDED_BURMESE_CHARACTER = 0xAA7F;

    /** The first codepoint of every line. */
    private final IntArrayList starts = new IntArrayList();
    /** The end of the visible part of every line. The spaces between it and the next line are hidden. */
    private final IntArrayList ends = new IntArrayList();
    /** The first codepoints of all words in the current paragraph. NULL if nothing needed them yet. */
    @Nullable
    private BitSet wordStarts;
    /** For every codepoint of the current paragraph, if a line can end behind it. The first one is the start of the paragraph. NULL if nothing needed them yet. */
    @Nullable
    private boolean[] lineEnds;

    int lineCount() {
        return this.starts.size();
    }

    int start(int line) {
        return this.starts.getInt(line);
    }

    int end(int line) {
        return this.ends.getInt(line);
    }

    /**
     * Breaks one paragraph and replaces the lines of the previous one.
     *
     * @param clusterEnds for the first codepoint of every cluster, where the cluster ends
     * @param carets the position in front of the first codepoint of every cluster, and the one at the end
     * @param maxWidth 0 for no limit
     */
    void breakLines(@NotNull int[] codepoints, @NotNull int[] clusterEnds, @NotNull float[] carets, int start, int end, float maxWidth, float letterSpacing) {
        this.starts.clear();
        this.ends.clear();
        this.wordStarts = null;
        this.lineEnds = null;
        int lineStart = start;
        do {
            lineStart = this.breakLine(codepoints, clusterEnds, carets, start, lineStart, end, maxWidth, letterSpacing);
        } while (lineStart < end);
    }

    /**
     * @return where the next line starts
     */
    private int breakLine(@NotNull int[] codepoints, @NotNull int[] clusterEnds, @NotNull float[] carets, int start, int lineStart, int end, float maxWidth, float letterSpacing) {
        // Most lines are short enough, so nobody has to look for places in them
        boolean fits = (maxWidth <= 0.0F) || ((carets[end] - carets[lineStart] - letterSpacing) <= maxWidth);
        int breakEnd = -1;
        int breakNext = -1;
        int previousCluster = -1;
        int cluster = lineStart;
        while (cluster < end) {
            int clusterEnd = clusterEnds[cluster];
            if (Character.isWhitespace(codepoints[cluster])) {
                // Spaces never have to fit. The ones in front of the first word are an indentation, so breaking there would only add an empty line.
                boolean continuesSpaces = (previousCluster >= 0) && Character.isWhitespace(codepoints[previousCluster]);
                if (!continuesSpaces && (previousCluster >= 0)) breakEnd = cluster;
                if (breakEnd >= 0) breakNext = clusterEnd;
            } else {
                boolean tooLong = (maxWidth > 0.0F) && ((carets[clusterEnd] - carets[lineStart] - letterSpacing) > maxWidth);
                if (!fits && (previousCluster >= 0) && (this.canBreakBetween(codepoints, start, end, previousCluster, cluster) || this.startsNextWord(codepoints, start, end, previousCluster, cluster))) {
                    breakEnd = cluster;
                    breakNext = cluster;
                }
                if (tooLong && (cluster > lineStart)) {
                    if (breakEnd < 0) {
                        breakEnd = cluster;
                        breakNext = cluster;
                    }
                    this.starts.add(lineStart);
                    this.ends.add(breakEnd);
                    return breakNext;
                }
            }
            previousCluster = cluster;
            cluster = clusterEnd;
        }
        this.starts.add(lineStart);
        this.ends.add(end);
        return end;
    }

    /**
     * Returns if the character belongs to one of the languages that have no spaces between their words. Only a dictionary knows where these words start.
     */
    private static boolean hasNoSpaces(int codepoint) {
        if ((codepoint < FIRST_THAI_CHARACTER) || ((codepoint > LAST_KHMER_CHARACTER) && ((codepoint < FIRST_EXTENDED_BURMESE_CHARACTER) || (codepoint > LAST_EXTENDED_BURMESE_CHARACTER)))) return false;
        return switch (UnicodeScript.of(codepoint)) {
            case THAI, LAO, KHMER, MYANMAR -> true;
            default -> false;
        };
    }

    /**
     * Returns if a word of these languages starts at a cluster, right behind another one.
     *
     * @param start the start of the paragraph
     */
    private boolean startsNextWord(@NotNull int[] codepoints, int start, int end, int previousCluster, int cluster) {
        if (!hasNoSpaces(codepoints[cluster]) || !hasNoSpaces(codepoints[previousCluster])) return false;
        if (this.wordStarts == null) {
            this.wordStarts = new BitSet(end);
            String text = new String(codepoints, start, end - start);
            BreakIterator words = BreakIterator.getLineInstance(ULocale.ROOT);
            words.setText(text);
            int codepoint = start;
            int previous = 0;
            for (int next = words.next(); next != BreakIterator.DONE; next = words.next()) {
                codepoint += text.codePointCount(previous, next);
                previous = next;
                this.wordStarts.set(codepoint);
            }
        }
        return this.wordStarts.get(cluster);
    }

    /**
     * Returns if a line can break between two clusters that follow each other, without a space and without a dictionary.
     *
     * @param start the start of the paragraph
     */
    private boolean canBreakBetween(@NotNull int[] codepoints, int start, int end, int previousCluster, int cluster) {
        int first = codepoints[previousCluster];
        int second = codepoints[cluster];
        if (first == ZERO_WIDTH_SPACE) return true;
        if ((first < FIRST_CJK_CHARACTER) && (second < FIRST_CJK_CHARACTER)) return false;
        if (!isBreakableScript(first) && !isBreakableScript(second)) return false;
        // The line has to end in front of the spaces then, and that's a possible end already
        if (Character.isWhitespace(first)) return false;
        if (this.lineEnds == null) {
            this.lineEnds = new boolean[end - start];
            new LineBreaks().find(Arrays.copyOfRange(codepoints, start, end), end - start, this.lineEnds);
        }
        // The last codepoint of the previous cluster
        return this.lineEnds[cluster - 1 - start];
    }

    /**
     * Returns if lines can break next to the character without a space, like in Chinese and Japanese. That's not the case for Korean, because it has spaces between its words.
     */
    private static boolean isBreakableScript(int codepoint) {
        if (codepoint < FIRST_CJK_CHARACTER) return false;
        return switch (UnicodeScript.of(codepoint)) {
            case HAN, HIRAGANA, KATAKANA, BOPOMOFO -> true;
            // Punctuation belongs to no script, but the ideographic and the wide one needs the same treatment as the characters around it
            case COMMON -> ((codepoint >= 0x3000) && (codepoint <= 0x30FF)) || ((codepoint >= 0xFF00) && (codepoint <= 0xFFEF));
            default -> false;
        };
    }

}
