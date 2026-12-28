package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.jetbrains.annotations.NotNull;
import java.lang.Character.UnicodeScript;

/**
 * Finds the places where text has to break to fit into a width. Lines break at spaces, between Chinese and Japanese characters, or inside of a word if there is no other option.
 */
final class LineBreaker {

    private static final int FIRST_CJK_CHARACTER = 0x2E80;
    /** Characters that must not be the first one of a line in Chinese and Japanese. */
    private static final String NOT_AT_START = "、。，．・：；？！゛゜ヽヾゝゞ々ー）］｝」』】〕〉》〗〙〟’”ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ…‥%％";
    /** Characters that must not be the last one of a line in Chinese and Japanese. */
    private static final String NOT_AT_END = "（［｛「『【〔〈《〖〘〝‘“";

    /** The first codepoint of every line. */
    private final IntArrayList starts = new IntArrayList();
    /** The end of the visible part of every line. The spaces between it and the next line are hidden. */
    private final IntArrayList ends = new IntArrayList();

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
        int lineStart = start;
        do {
            lineStart = this.breakLine(codepoints, clusterEnds, carets, lineStart, end, maxWidth, letterSpacing);
        } while (lineStart < end);
    }

    /**
     * @return where the next line starts
     */
    private int breakLine(@NotNull int[] codepoints, @NotNull int[] clusterEnds, @NotNull float[] carets, int lineStart, int end, float maxWidth, float letterSpacing) {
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
                if ((previousCluster >= 0) && canBreakBetween(codepoints[previousCluster], codepoints[cluster])) {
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

    private static boolean canBreakBetween(int first, int second) {
        if ((first < FIRST_CJK_CHARACTER) && (second < FIRST_CJK_CHARACTER)) return false;
        return (isBreakableScript(first) || isBreakableScript(second)) && !Character.isWhitespace(first) && (NOT_AT_START.indexOf(second) < 0) && (NOT_AT_END.indexOf(first) < 0);
    }

    /**
     * Korean isn't one of them, because it has spaces between its words.
     */
    private static boolean isBreakableScript(int codepoint) {
        if (codepoint < FIRST_CJK_CHARACTER) return false;
        return switch (UnicodeScript.of(codepoint)) {
            case HAN, HIRAGANA, KATAKANA, BOPOMOFO -> true;
            // Punctuation belongs to no script, but the ideographic one needs the same treatment as the characters around it
            case COMMON -> (codepoint >= 0x3000) && (codepoint <= 0x30FF);
            default -> false;
        };
    }

}
