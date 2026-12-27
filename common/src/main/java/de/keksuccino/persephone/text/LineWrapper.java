package de.keksuccino.persephone.text;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Wraps components into multiple lines that fit into a width, and keeps their styles. Lines break at spaces if possible. Only works on the client, because servers have no fonts.<br>
 * {@link Font#split(FormattedText, int)} does the same for text that only gets drawn. This class is for everything that still needs components, like widgets and tooltips.
 */
public final class LineWrapper {

    private LineWrapper() {
    }

    /**
     * @return At least one line. Blank lines stay.
     */
    @NotNull
    public static List<Component> wrap(@NotNull Component text, int maxWidth, @NotNull Font font) {
        return wrap(List.of(text), maxWidth, font);
    }

    /**
     * @return At least one line for every given one. Blank lines stay.
     */
    @NotNull
    public static List<Component> wrap(@NotNull List<? extends Component> lines, int maxWidth, @NotNull Font font) {
        return wrap(lines, maxWidth, font.getSplitter());
    }

    @NotNull
    static List<Component> wrap(@NotNull List<? extends Component> lines, int maxWidth, @NotNull StringSplitter splitter) {
        List<Component> wrappedLines = new ArrayList<>(lines.size());
        for (Component line : lines) {
            // Minecraft loses the style of the component when it wraps text with formatting codes in it, so they have to be real styles first
            List<FormattedText> parts = splitter.splitLines(ComponentConverter.toComponent(line), maxWidth, Style.EMPTY);
            // Minecraft doesn't return any lines for empty text
            if (parts.isEmpty()) wrappedLines.add(Component.empty());
            for (FormattedText part : parts) wrappedLines.add(ComponentConverter.toComponent(part));
        }
        return wrappedLines;
    }

}
