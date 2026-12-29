package de.keksuccino.persephone.text;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.ToFloatFunction;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Wraps text like {@link LineWrapper}, but keeps lists and indented text readable: Wrapped lines start below the text of their first line instead of at the left edge.
 *
 * <pre>{@code
 *   • This is the first line of a
 *     list item, and this the second
 * }</pre>
 *
 * Bullets are characters like {@code •}, {@code -} and {@code *} with a space after them. Only works on the client, because servers have no fonts.
 */
public final class IndentedLineWrapper {

    private static final String BULLETS = "•◦▪▫‣·-*";
    private static final char NO_BREAK_SPACE = '\u00A0';

    private IndentedLineWrapper() {
    }

    /**
     * Wraps text for the font of Minecraft.
     *
     * @param text Can have multiple lines, which all have their own indentation.
     * @return At least one line. Blank lines stay.
     */
    @NotNull
    public static List<Line> wrap(@NotNull Component text, int maxWidth, @NotNull Font font) {
        return wrap(text, maxWidth, font.getSplitter());
    }

    @NotNull
    static List<Line> wrap(@NotNull Component text, int maxWidth, @NotNull StringSplitter splitter) {
        return wrap(text, maxWidth, splitter::stringWidth, (line, width) -> LineWrapper.wrap(List.of(line), width.intValue(), splitter));
    }

    /**
     * Wraps text for a smooth font. Only works in the main thread. If you keep the result, wrap the text again when {@link SmoothFont#getRevision()} changes.
     *
     * @param text Can have multiple lines, which all have their own indentation.
     * @param maxWidth How wide the lines can be, in GUI units.
     * @param size The size the text gets drawn with, in GUI units like {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE}, and not a scale.
     * @return At least one line. Blank lines stay.
     */
    @NotNull
    public static List<Line> wrap(@NotNull Component text, float maxWidth, @NotNull SmoothFont font, float size) {
        return wrap(text, maxWidth, indentation -> SmoothTextRenderer.getWidth(font, indentation, size), (line, width) -> LineWrapper.wrap(line, width, font, size));
    }

    /**
     * Wraps text with everything that can measure text, see {@link LineWrapper#wrap(List, float, ToFloatFunction)}.
     *
     * @param text Can have multiple lines, which all have their own indentation.
     * @return At least one line. Blank lines stay.
     */
    @NotNull
    public static List<Line> wrap(@NotNull Component text, float maxWidth, @NotNull ToFloatFunction<FormattedText> measurer) {
        return wrap(text, maxWidth, measurer, (line, width) -> LineWrapper.wrap(line, width, measurer));
    }

    @NotNull
    private static List<Line> wrap(@NotNull Component text, float maxWidth, @NotNull ToFloatFunction<? super Component> measurer, @NotNull BiFunction<Component, Float, List<Component>> wrapper) {
        List<Line> lines = new ArrayList<>();
        for (Component line : TextLines.splitLines(text)) {
            StyledText styledLine = StyledText.of(line);
            int length = styledLine.getText().length();
            int indentLength = getIndentLength(styledLine.getText());
            Component indentation = styledLine.slice(0, indentLength);
            float indent = (indentLength > 0) ? measurer.applyAsFloat(indentation) : 0.0F;
            // Deep indentations would leave too little room for the text, so these lines wrap like normal ones
            if (indent > (maxWidth / 2.0F)) indentLength = 0;
            if (indentLength == 0) {
                for (Component wrapped : wrapper.apply(line, maxWidth)) lines.add(new Line(wrapped, 0.0F));
                continue;
            }
            List<Component> wrappedLines = wrapper.apply(styledLine.slice(indentLength, length), maxWidth - indent);
            // Needs a new component, because components remember their visible text after measuring them, so they wouldn't show anything that gets appended later
            lines.add(new Line(Component.empty().append(indentation).append(wrappedLines.getFirst()), 0.0F));
            for (int i = 1; i < wrappedLines.size(); i++) lines.add(new Line(wrappedLines.get(i), indent));
        }
        return lines;
    }

    /**
     * @return The number of characters in front of the text of the line, which are the spaces at its start, and a bullet with the spaces after it. 0 if there is no text after them.
     */
    static int getIndentLength(@NotNull String line) {
        int length = skipSpaces(line, 0);
        if (((length + 1) < line.length()) && (BULLETS.indexOf(line.charAt(length)) >= 0) && isSpace(line.charAt(length + 1))) length = skipSpaces(line, length + 1);
        return (length < line.length()) ? length : 0;
    }

    private static int skipSpaces(@NotNull String text, int start) {
        int index = start;
        while ((index < text.length()) && isSpace(text.charAt(index))) index++;
        return index;
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || (character == NO_BREAK_SPACE);
    }

    /**
     * @param indent How far the line has to move to the right when it gets drawn, in the unit of the maximum width. The first line of a list item has no indent, because its text still
     *               starts with the original spaces and the bullet.
     */
    public record Line(@NotNull Component text, float indent) {
    }

}
