package de.keksuccino.persephone.markdown;

import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * For scrolling the text of a {@link MarkdownRenderer} to a line, a headline or a found text. {@link MarkdownRenderer#getLinePositions()} returns it.
 *
 * <pre>{@code
 * ScrollArea area = scrollableRenderer.getScrollArea();
 * area.updateLayout();
 * MarkdownLinePositions positions = scrollableRenderer.getMarkdownRenderer().getLinePositions();
 * area.getVerticalBar().setOffset((float) positions.find("Version 2.0"));
 * }</pre>
 *
 * <p>A position is how far the text has to be scrolled so the line is at the top, with a small gap above it. It isn't a position on the screen, but the value for
 * {@link de.keksuccino.persephone.rendering.scroll.ScrollBar#setOffset(float)} if the text is the first entry of the scroll area.</p>
 *
 * <ul>
 *     <li>Call {@link de.keksuccino.persephone.rendering.scroll.ScrollArea#updateLayout()} first. It gives the text its width and finds out how far it can get
 *     scrolled. Without it, both are wrong if the text just changed or never got rendered.</li>
 *     <li>Don't keep positions for later. They change with the text, its width and its style, and when images finish loading.</li>
 *     <li>All methods go through the lines of the text, so only call them when something should scroll and not in every frame.</li>
 * </ul>
 */
public final class MarkdownLinePositions {

    private final MarkdownRenderer renderer;
    /** Where the render lines of the line of the text that gets searched start in its text. Kept between searches, so searching makes no garbage. */
    private int[] renderLineStarts = new int[8];

    MarkdownLinePositions(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
    }

    /**
     * Calls the consumer with the position of every line, from the top of the text to the bottom. For example, a button for the next headline can scroll to the
     * first position that is bigger than {@link de.keksuccino.persephone.rendering.scroll.ScrollBar#getOffset()}.
     *
     * <p>If a line wraps, every part of it has its own position. Blank lines that take no space are left out.</p>
     *
     * @param headlinesOnly If only headlines count. A long headline that wraps has several positions as well.
     */
    public void forEach(boolean headlinesOnly, @NotNull DoubleConsumer consumer) {
        this.renderer.refresh(false);
        List<MarkdownTextLine> lines = this.renderer.lines;
        for (int i = 0; i < lines.size(); i++) {
            MarkdownTextLine line = lines.get(i);
            if (line.collapsed || line.fragments.isEmpty()) continue;
            if (headlinesOnly && (line.fragments.getFirst().headlineLevel == 0)) continue;
            consumer.accept(this.positionOf(line));
        }
    }

    /**
     * Returns the position of the line with the given number. Every line break of the text starts a new line, no matter how often a line wraps.
     *
     * <ul>
     *     <li>{@code %n%}, a typed {@code \n} and line breaks in the values of placeholders also count, so the numbers can differ from the ones in a text editor.</li>
     *     <li>A line that shows nothing itself, like the one that opens a code block, has the position of the next line that shows something.</li>
     *     <li>All lines of a table have the position of the table.</li>
     *     <li>If the number is too high, it's the position of the last line.</li>
     * </ul>
     *
     * @param lineNumber The number of the line, starting at 1.
     * @return The position, or NaN if the text has no lines. Scroll bars ignore NaN.
     */
    public double find(int lineNumber) {
        this.renderer.refresh(false);
        List<MarkdownTextLine> lines = this.renderer.lines;
        int sourceLine = Math.max(0, lineNumber - 1);
        MarkdownTextLine last = null;
        for (int i = 0; i < lines.size(); i++) {
            MarkdownTextLine line = lines.get(i);
            if (line.fragments.isEmpty()) continue;
            if (line.fragments.getFirst().lastSourceLine >= sourceLine) return this.positionOf(line);
            last = line;
        }
        return (last != null) ? this.positionOf(last) : Double.NaN;
    }

    /**
     * Returns the position of the first line that contains the given text. Upper and lower case make no difference, and there is no way to find later matches.
     *
     * <ul>
     *     <li>Search for what people see, so without format markers like the asterisks around bold text.</li>
     *     <li>The line can wrap in the middle of the found text. The position is where the found text starts then. Text that goes over a line break or over two
     *     cells of a table never gets found.</li>
     *     <li>Text in a table has the position of the table.</li>
     *     <li>The alternative texts of images, the labels of callouts, the numbers of list items and the targets of links don't get searched.</li>
     * </ul>
     *
     * @return The position, or NaN if nothing got found or the given text is empty. Scroll bars ignore NaN.
     */
    public double find(@NotNull String text) {
        if (text.isEmpty()) return Double.NaN;
        this.renderer.refresh(false);
        List<MarkdownTextLine> lines = this.renderer.lines;
        StringBuilder lineText = new StringBuilder();
        int firstRenderLine = 0;
        for (int i = 0; i < lines.size(); i++) {
            MarkdownTextLine line = lines.get(i);
            int renderLine = i - firstRenderLine;
            if (renderLine == this.renderLineStarts.length) this.renderLineStarts = Arrays.copyOf(this.renderLineStarts, renderLine * 2);
            this.renderLineStarts[renderLine] = lineText.length();
            boolean endsLineOfText = line.fragments.isEmpty();
            for (int f = 0; f < line.fragments.size(); f++) {
                MarkdownTextFragment fragment = line.fragments.get(f);
                if (fragment.table != null) {
                    appendTableText(lineText, fragment.table);
                } else {
                    lineText.append(fragment.text);
                }
                if (fragment.naturalLineBreakAfter) endsLineOfText = true;
            }
            if (!endsLineOfText && (i < (lines.size() - 1))) continue;
            int found = StringUtils.indexOfIgnoreCase(lineText, text);
            if (found != -1) {
                int foundRenderLine = renderLine;
                while ((foundRenderLine > 0) && (this.renderLineStarts[foundRenderLine] > found)) foundRenderLine--;
                return this.positionOf(lines.get(firstRenderLine + foundRenderLine));
            }
            lineText.setLength(0);
            firstRenderLine = i + 1;
        }
        return Double.NaN;
    }

    /**
     * Adds the text of every cell of a table. The cells are lines of their own, so nothing gets found across two of them.
     */
    private static void appendTableText(@NotNull StringBuilder text, @NotNull MarkdownTableContext table) {
        for (MarkdownTableContext.Row row : table.rows) {
            for (MarkdownTableContext.Cell cell : row.cells) {
                for (MarkdownTextFragment fragment : cell.fragments) {
                    text.append(fragment.text);
                }
                text.append('\n');
            }
        }
    }

    private double positionOf(@NotNull MarkdownTextLine line) {
        MarkdownTextLine previous = line.getPreviousLine();
        // Lines can overlap, which is no space between them
        float spaceAbove = Math.max(0.0F, line.offsetY - ((previous != null) ? (previous.offsetY + previous.lineHeight) : 0.0F));
        return line.offsetY - Math.min(this.renderer.scaling.padding(), spaceAbove);
    }

}
