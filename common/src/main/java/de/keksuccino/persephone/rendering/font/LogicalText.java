package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The text of a component in the order it gets read, with its complete styles. Text in languages like Arabic gets shown in a different order, but it has to get split into lines in this one.
 */
final class LogicalText implements FormattedCharSink {

    private final TextContent content;
    private final List<Style> styles = new ArrayList<>();
    private boolean shortened;

    private LogicalText(@NotNull LayoutOptions options) {
        this.content = new TextContent(64).reset(options);
    }

    @NotNull
    static LogicalText of(@NotNull Component text, @NotNull LayoutOptions options) {
        LogicalText result = new LogicalText(options);
        StringDecomposer.iterateFormatted(text, Style.EMPTY, result);
        return result;
    }

    @Override
    public boolean accept(int index, @NotNull Style style, int codepoint) {
        this.styles.add(style);
        // The lines get laid out again later, and must not break at these places then
        boolean hiddenLineBreak = (codepoint == '\n') && !this.content.options().multiline();
        return this.content.accept(index, style, hiddenLineBreak ? ' ' : codepoint);
    }

    /**
     * Wraps the text and returns a component for every line. Empty lines are empty components. If the text has too many lines, the last one ends with an ellipsis.
     */
    @NotNull
    List<Component> split(@NotNull SmoothFont font) {
        GlyphLayout layout = TextShaper.shape(font, this.content);
        this.shortened = layout.shortened;
        List<Component> lines = new ArrayList<>(Math.max(1, layout.lineCount));
        for (int line = 0; line < layout.lineCount; line++) {
            lines.add(this.slice(layout.lineStarts[line], layout.lineEnds[line]));
        }
        if (lines.isEmpty()) lines.add(Component.empty());
        // The line has no width if there isn't even enough space for the ellipsis
        if (layout.shortened && (layout.lineWidths[layout.lineCount - 1] > 0.0F)) {
            int lastCodepoint = Math.max(layout.lineStarts[layout.lineCount - 1], layout.lineEnds[layout.lineCount - 1] - 1);
            Component ellipsis = Component.literal(Character.toString(TextShaper.ELLIPSIS)).setStyle(this.styles.get(lastCodepoint));
            lines.set(lines.size() - 1, Component.empty().append(lines.getLast()).append(ellipsis));
        }
        return lines;
    }

    /**
     * Returns if {@link #split} had to hide the end of the text.
     */
    boolean isShortened() {
        return this.shortened;
    }

    @NotNull
    private Component slice(int start, int end) {
        MutableComponent component = Component.empty();
        int partStart = start;
        for (int i = start; i < end; i++) {
            if (((i + 1) < end) && this.styles.get(i + 1).equals(this.styles.get(partStart))) continue;
            MutableComponent part = Component.literal(new String(this.content.codepoints(), partStart, (i + 1) - partStart)).setStyle(this.styles.get(partStart));
            // Most lines only have one style, so they don't need any children
            if ((partStart == start) && ((i + 1) == end)) return part;
            component.append(part);
            partStart = i + 1;
        }
        return component;
    }

}
