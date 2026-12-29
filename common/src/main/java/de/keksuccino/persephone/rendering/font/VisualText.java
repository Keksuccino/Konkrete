package de.keksuccino.persephone.rendering.font;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.lang.UCharacterDirection;
import com.ibm.icu.lang.UProperty;
import com.ibm.icu.text.Bidi;
import com.ibm.icu.text.BidiRun;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.locale.Language;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Puts text into the order it gets drawn in. Languages like Arabic and Hebrew go from right to left, but numbers and other languages between them still go from left to right.
 *
 * <p>The game can do that too, but it doesn't know the limits of the text. Text has to get split into lines before its order changes, because the end of a sentence would be in the first line otherwise. The game also replaces
 * the letters, see {@link ArabicForms}, and tears characters apart that consist of multiple codepoints, like most emojis.</p>
 */
final class VisualText {

    private final TextContent source;
    private final LayoutOptions options;
    private final int[] codepoints;
    private final TextContent result;
    private boolean shortened;

    /** The paragraph that gets reordered right now. All of its indexes are relative to its start. */
    private final Bidi paragraph = new Bidi();
    private int paragraphStart;
    private int paragraphEnd;
    private final IntArrayList clusters = new IntArrayList();

    private VisualText(@NotNull TextContent source) {
        this.source = source;
        this.options = source.options();
        this.codepoints = source.codepoints();
        // The lines are final after this, so nothing is allowed to split them again
        this.result = source.createReordered(new LayoutOptions(true, this.options.letterSpacing(), 0.0F, 0), source.length());
    }

    /**
     * Changes the order of a text and splits it into lines, with a line break between them. If it has too many lines, the last one ends with an ellipsis.
     *
     * @param text has to be in {@linkplain TextOrder#READING reading order}
     */
    @NotNull
    static VisualText of(@NotNull SmoothFont font, @NotNull TextContent text) {
        VisualText result = new VisualText(text);
        boolean limited = (result.options.maxWidth() > 0.0F) || (result.options.maxLines() > 0);
        result.addParagraphs(limited ? TextShaper.shape(font, text) : null);
        return result;
    }

    @NotNull
    TextContent content() {
        return this.result;
    }

    /**
     * Returns if the end of the text is missing, because it has too many lines.
     */
    boolean isShortened() {
        return this.shortened;
    }

    /**
     * @param lines NULL if every paragraph is a single line
     */
    private void addParagraphs(@Nullable GlyphLayout lines) {
        int length = this.source.length();
        int line = 0;
        int start = 0;
        while (true) {
            int end = start;
            while ((end < length) && !(this.options.multiline() && (this.codepoints[end] == '\n'))) end++;
            this.paragraphStart = start;
            this.paragraphEnd = end;
            this.analyzeParagraph(end, defaultLevel(), false);
            if (lines == null) this.addLine(start, end, false);
            for (; (lines != null) && (line < lines.lineCount) && (lines.lineStarts[line] <= end); line++) {
                if (lines.shortened && ((line + 1) == lines.lineCount)) {
                    // The line has no width if there isn't even enough space for the ellipsis
                    this.addShortenedLine(lines.lineStarts[line], lines.lineEnds[line], lines.lineWidths[line] > 0.0F);
                    return;
                }
                this.addLine(lines.lineStarts[line], lines.lineEnds[line], false);
            }
            if (end == length) return;
            start = end + 1;
        }
    }

    /**
     * The direction of paragraphs that don't contain any letters. All others have the one of their first letter.
     */
    private static byte defaultLevel() {
        return Language.getInstance().isDefaultRightToLeft() ? Bidi.LEVEL_DEFAULT_RTL : Bidi.LEVEL_DEFAULT_LTR;
    }

    private void analyzeParagraph(int end, byte level, boolean ellipsis) {
        char[] characters = new char[(end - this.paragraphStart) + (ellipsis ? 1 : 0)];
        for (int i = this.paragraphStart; i < end; i++) {
            characters[i - this.paragraphStart] = toBidiCharacter(this.visibleCodepoint(i));
        }
        if (ellipsis) characters[characters.length - 1] = (char)TextShaper.ELLIPSIS;
        this.paragraph.setPara(characters, level, null);
    }

    /**
     * Replaces everything that needs two characters with a single one that has the same direction, so all indexes stay the same.
     */
    private static char toBidiCharacter(int codepoint) {
        int direction = UCharacter.getDirection(codepoint);
        // Only the line breaks that are left here, like the first half of the ones from Windows. They would split the paragraph.
        if (direction == UCharacterDirection.BLOCK_SEPARATOR) return ' ';
        if (Character.isBmpCodePoint(codepoint)) return (char)codepoint;
        return switch (direction) {
            case UCharacterDirection.LEFT_TO_RIGHT -> 'A';
            case UCharacterDirection.RIGHT_TO_LEFT -> '\u05D0';
            case UCharacterDirection.RIGHT_TO_LEFT_ARABIC -> '\u0627';
            case UCharacterDirection.EUROPEAN_NUMBER -> '0';
            case UCharacterDirection.ARABIC_NUMBER -> '\u0660';
            case UCharacterDirection.DIR_NON_SPACING_MARK -> '\u0300';
            case UCharacterDirection.BOUNDARY_NEUTRAL -> '\u200B';
            default -> '*';
        };
    }

    /**
     * Line breaks that don't start a new line are spaces.
     */
    private int visibleCodepoint(int index) {
        return (this.codepoints[index] == '\n') ? ' ' : this.codepoints[index];
    }

    private void addShortenedLine(int start, int end, boolean ellipsis) {
        this.shortened = true;
        // The hidden text can't change the order of the visible one, except for the direction of the whole paragraph
        this.analyzeParagraph(end, this.paragraph.getParaLevel(), ellipsis);
        this.addLine(start, end, ellipsis);
    }

    private void addLine(int start, int end, boolean ellipsis) {
        if (start > 0) this.result.append(this.source, start - 1, '\n');
        int limit = ellipsis ? (end + 1) : end;
        if (limit == start) return;
        Bidi line = this.paragraph.setLine(start - this.paragraphStart, limit - this.paragraphStart);
        for (int i = 0; i < line.countRuns(); i++) {
            BidiRun run = line.getVisualRun(i);
            if (run.isOddRun()) {
                this.addReversed(start + run.getStart(), start + run.getLimit(), start, end);
            } else {
                for (int index = start + run.getStart(); index < (start + run.getLimit()); index++) {
                    this.add(index, end, false);
                }
            }
        }
    }

    /**
     * Adds a part that goes from right to left. The letters of these languages get reversed together with their marks, but all other clusters stay as they are.
     */
    private void addReversed(int start, int limit, int lineStart, int lineEnd) {
        this.clusters.clear();
        for (int cluster = start; cluster < limit; cluster = (cluster < lineEnd) ? UnicodeClusters.findEnd(this.codepoints, cluster, Math.min(limit, lineEnd)) : limit) {
            this.clusters.add(cluster);
        }
        int clusterEnd = limit;
        for (int i = this.clusters.size() - 1; i >= 0; i--) {
            int cluster = this.clusters.getInt(i);
            if ((cluster < lineEnd) && RightToLeft.isLetter(this.codepoints[cluster])) {
                if ((clusterEnd == lineEnd) && this.isConnected(lineEnd)) this.addJoiner(clusterEnd - 1);
                for (int index = clusterEnd - 1; index >= cluster; index--) {
                    this.add(index, lineEnd, false);
                }
                if ((cluster == lineStart) && this.isConnected(lineStart)) this.addJoiner(cluster);
            } else {
                for (int index = cluster; index < clusterEnd; index++) {
                    this.add(index, lineEnd, true);
                }
            }
            clusterEnd = cluster;
        }
    }

    private void add(int index, int lineEnd, boolean mirrored) {
        if (index == lineEnd) {
            this.result.append(this.source, Math.max(this.paragraphStart, lineEnd - 1), TextShaper.ELLIPSIS);
        } else {
            int codepoint = this.visibleCodepoint(index);
            this.result.append(this.source, index, mirrored ? UCharacter.getMirror(codepoint) : codepoint);
        }
    }

    /**
     * Returns if a character is connected with the one in front of it, like most letters in an Arabic word.
     */
    private boolean isConnected(int index) {
        if ((index <= this.paragraphStart) || (index >= this.paragraphEnd)) return false;
        int type = UCharacter.getIntPropertyValue(this.codepoints[index], UProperty.JOINING_TYPE);
        if ((type != UCharacter.JoiningType.DUAL_JOINING) && (type != UCharacter.JoiningType.RIGHT_JOINING) && (type != UCharacter.JoiningType.JOIN_CAUSING)) return false;
        int previous = index - 1;
        int previousType = UCharacter.JoiningType.TRANSPARENT;
        // Marks don't change anything about it
        while ((previous >= this.paragraphStart) && (previousType == UCharacter.JoiningType.TRANSPARENT)) {
            previousType = UCharacter.getIntPropertyValue(this.codepoints[previous--], UProperty.JOINING_TYPE);
        }
        return (previousType == UCharacter.JoiningType.DUAL_JOINING) || (previousType == UCharacter.JoiningType.LEFT_JOINING) || (previousType == UCharacter.JoiningType.JOIN_CAUSING);
    }

    /**
     * Letters at the place where a word got split stay the ones from inside of a word. That's how it should look, and other ones would have another width, so the line could get too long.
     */
    private void addJoiner(int index) {
        this.result.append(this.source, index, UnicodeClusters.ZERO_WIDTH_JOINER);
    }

}
