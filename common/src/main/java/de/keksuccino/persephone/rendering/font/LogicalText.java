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
 * The text of a component in the order it gets read, with its complete styles, to split it into one component per line.
 */
final class LogicalText implements FormattedCharSink {

    private final TextContent content;
    private final List<Style> styles = new ArrayList<>();

    private LogicalText(@NotNull LayoutOptions options) {
        this.content = new TextContent(64).reset(options, TextOrder.READING);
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
        return this.content.accept(index, style, codepoint);
    }

    /**
     * Wraps the text and returns a component for every line. Empty lines are empty components.
     */
    @NotNull
    List<Component> split(@NotNull SmoothFont font) {
        GlyphLayout layout = TextShaper.shape(font, this.content);
        List<Component> lines = new ArrayList<>(Math.max(1, layout.lineCount));
        for (int line = 0; line < layout.lineCount; line++) {
            lines.add(this.slice(layout.lineStarts[line], layout.lineEnds[line]));
        }
        if (lines.isEmpty()) lines.add(Component.empty());
        return lines;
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
