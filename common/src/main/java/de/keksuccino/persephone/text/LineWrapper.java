package de.keksuccino.persephone.text;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.util.ToFloatFunction;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Wraps components into multiple lines that fit into a width, and keeps their styles. Lines break at spaces if possible. Only works on the client, because servers have no fonts.<br>
 * {@link Font#split(FormattedText, int)} does the same for text that only gets drawn. This class is for everything that still needs components, like widgets and tooltips, and for
 * everything that doesn't use the font of Minecraft.
 *
 * @see IndentedLineWrapper
 */
public final class LineWrapper {

    /** How many characters the first line of a text probably has. The better the guess, the less often the text has to get measured. */
    private static final int FIRST_LINE_GUESS = 48;
    /** Smaller than every character, so every line only gets one. */
    private static final float MIN_SMOOTH_WIDTH = 0.01F;

    private LineWrapper() {
    }

    // ---------------------------------------- Font of Minecraft ----------------------------------------

    /**
     * Wraps a component for the font of Minecraft.
     *
     * @return At least one line. Blank lines stay.
     */
    @NotNull
    public static List<Component> wrap(@NotNull Component text, int maxWidth, @NotNull Font font) {
        return wrap(List.of(text), maxWidth, font);
    }

    /**
     * Wraps multiple lines for the font of Minecraft.
     *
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

    // ---------------------------------------- Smooth Fonts ----------------------------------------

    /**
     * Wraps a component for a smooth font. Works like {@link #wrap(List, float, SmoothFont, float)}, and also only in the main thread.
     *
     * @param size The size the text gets drawn with, in GUI units like {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE}, and not a scale.
     */
    @NotNull
    public static List<Component> wrap(@NotNull Component text, float maxWidth, @NotNull SmoothFont font, float size) {
        return wrap(List.of(text), maxWidth, font, size);
    }

    /**
     * Wraps lines for a smooth font. Also breaks them between Chinese and Japanese characters, and between the words of languages without spaces, like Thai. Only works in the main thread, like everything
     * with smooth fonts.
     *
     * <p>If you keep the result, wrap the lines again when {@link SmoothFont#getRevision()} changes, because text can get another width while the game runs.</p>
     *
     * @param maxWidth How wide the lines can be, in GUI units. Every line has at least one character, even if that is wider.
     * @param size The size the text gets drawn with, in GUI units like {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE}, and not a scale.
     * @return At least one line for every given one. Blank lines stay.
     */
    @NotNull
    public static List<Component> wrap(@NotNull List<? extends Component> lines, float maxWidth, @NotNull SmoothFont font, float size) {
        // For the renderer, 0 means that there is no limit. Here, it has to be a very small width, like for all other fonts.
        return SmoothTextRenderer.wrap(font, lines, size, Math.max(maxWidth, MIN_SMOOTH_WIDTH));
    }

    // ---------------------------------------- Other Fonts ----------------------------------------

    /**
     * Works like {@link #wrap(List, float, ToFloatFunction)}, for a single component.
     */
    @NotNull
    public static List<Component> wrap(@NotNull Component text, float maxWidth, @NotNull ToFloatFunction<FormattedText> measurer) {
        return wrap(List.of(text), maxWidth, measurer);
    }

    /**
     * Wraps lines with everything that can measure text. Never cuts through emojis and letters with accents. Leaves out the whitespace where a line breaks.<br>
     * Has to measure parts of the text multiple times, so keep the result instead of wrapping the same text in every frame.
     *
     * @param maxWidth How wide the lines can be, in the unit of the measurer. Every line has at least one character, even if that is wider.
     * @param measurer Returns the width of a text on a single line.
     * @return At least one line for every given one. Blank lines stay.
     */
    @NotNull
    public static List<Component> wrap(@NotNull List<? extends Component> lines, float maxWidth, @NotNull ToFloatFunction<FormattedText> measurer) {
        List<Component> wrappedLines = new ArrayList<>(lines.size());
        for (Component line : lines) {
            StyledText text = StyledText.of(line);
            int start = 0;
            int lineBreak;
            while ((lineBreak = text.getText().indexOf('\n', start)) >= 0) {
                wrapLine(text, start, lineBreak, maxWidth, measurer, wrappedLines);
                start = lineBreak + 1;
            }
            wrapLine(text, start, text.getText().length(), maxWidth, measurer, wrappedLines);
        }
        return wrappedLines;
    }

    private static void wrapLine(@NotNull StyledText text, int start, int end, float maxWidth, @NotNull ToFloatFunction<FormattedText> measurer, @NotNull List<Component> output) {
        String plainText = text.getText();
        int lineStart = start;
        int guess = FIRST_LINE_GUESS;
        do {
            int fittingEnd = findFittingEnd(text, lineStart, end, guess, maxWidth, measurer);
            int lineEnd = fittingEnd;
            int nextStart = fittingEnd;
            if (fittingEnd < end) {
                int space = findLastSpace(plainText, lineStart, fittingEnd);
                if (space >= 0) lineEnd = nextStart = space;
                while ((lineEnd > lineStart) && Character.isWhitespace(plainText.charAt(lineEnd - 1))) lineEnd--;
                while ((nextStart < end) && Character.isWhitespace(plainText.charAt(nextStart))) nextStart++;
            }
            output.add(text.slice(lineStart, lineEnd));
            guess = fittingEnd - lineStart;
            lineStart = nextStart;
        } while (lineStart < end);
    }

    /**
     * Searches around the guess first, because measuring the whole rest of a long text for every line would be slow.
     *
     * @return The end of the longest text that starts at the index and fits into the width. The text has at least one character.
     */
    private static int findFittingEnd(@NotNull StyledText text, int start, int end, int guess, float maxWidth, @NotNull ToFloatFunction<FormattedText> measurer) {
        String plainText = text.getText();
        int fitting = start;
        int tooLong = end + 1;
        int step = 4;
        while (fitting < end) {
            int middle;
            if (tooLong <= end) {
                middle = (fitting > start) ? ((fitting + tooLong) >>> 1) : (tooLong - step);
            } else {
                middle = Math.min(end, (fitting > start) ? (fitting + step) : (start + guess));
            }
            step *= 2;
            int candidate = Graphemes.floor(plainText, middle);
            if (candidate <= fitting) candidate = Math.min(end, Graphemes.ceil(plainText, fitting + 1));
            if (candidate >= tooLong) break;
            if (measurer.applyAsFloat(text.slice(start, candidate)) <= maxWidth) {
                fitting = candidate;
            } else {
                tooLong = candidate;
            }
        }
        return (fitting > start) ? fitting : Math.min(end, Graphemes.ceil(plainText, start + 1));
    }

    /**
     * @param fittingEnd The end of the text that fits. A space right behind it counts too, because the space at the end of a line doesn't need any room.
     * @return The last space where the line can break, or -1 if the line only has one word, so the word itself has to break.
     */
    private static int findLastSpace(@NotNull String text, int lineStart, int fittingEnd) {
        int space = fittingEnd;
        while ((space > lineStart) && !Character.isWhitespace(text.charAt(space))) space--;
        for (int i = lineStart; i < space; i++) {
            if (!Character.isWhitespace(text.charAt(i))) return space;
        }
        // Breaking at the spaces in front of the first word would only add a blank line
        return -1;
    }

    // ---------------------------------------- Size ----------------------------------------

    /**
     * @return The width of the widest line in the font of Minecraft, or 0 if there are no lines.
     */
    public static int getMaxWidth(@NotNull Iterable<? extends FormattedText> lines, @NotNull Font font) {
        return Mth.ceil(getMaxWidth(lines, font.getSplitter()::stringWidth));
    }

    /**
     * Measures lines in a smooth font. Only works in the main thread.
     *
     * @param size The size the text gets drawn with, in GUI units like {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE}, and not a scale.
     * @return The width of the widest line in GUI units, or 0 if there are no lines.
     */
    public static float getMaxWidth(@NotNull Iterable<? extends Component> lines, @NotNull SmoothFont font, float size) {
        float maxWidth = 0.0F;
        for (Component line : lines) maxWidth = Math.max(maxWidth, SmoothTextRenderer.getWidth(font, line, size));
        return maxWidth;
    }

    /**
     * @return The width of the widest line, or 0 if there are no lines.
     */
    public static float getMaxWidth(@NotNull Iterable<? extends FormattedText> lines, @NotNull ToFloatFunction<FormattedText> measurer) {
        float maxWidth = 0.0F;
        for (FormattedText line : lines) maxWidth = Math.max(maxWidth, measurer.applyAsFloat(line));
        return maxWidth;
    }

}
