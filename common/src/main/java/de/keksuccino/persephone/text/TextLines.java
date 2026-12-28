package de.keksuccino.persephone.text;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Works with the lines of text. All methods understand the line breaks of every system ({@code \n}, {@code \r\n} and {@code \r}), and the special ones that can be in text
 * that was copied from other programs, like vertical tabs in Word.
 */
public final class TextLines {

    private TextLines() {
    }

    public static boolean containsLineBreak(@NotNull String text) {
        return findLineBreak(text, 0) < text.length();
    }

    /**
     * Splits the text at its line breaks. Empty lines stay, also at the end, so joining the lines with {@code \n} only changes the kind of the line breaks.
     *
     * @return A new list that has at least one line.
     */
    @NotNull
    public static List<String> splitLines(@NotNull String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        int end;
        while ((end = findLineBreak(text, start)) < text.length()) {
            lines.add(text.substring(start, end));
            start = skipLineBreak(text, end);
        }
        lines.add(text.substring(start));
        return lines;
    }

    /**
     * Works like {@link #splitLines(String)}, but keeps the styles. The new components only consist of literal text without formatting codes, so a code also affects the lines after it,
     * like when Minecraft draws the text.
     *
     * @return A new list that has at least one line.
     */
    @NotNull
    public static List<Component> splitLines(@NotNull FormattedText text) {
        StyledText styledText = StyledText.of(text);
        String plainText = styledText.getText();
        List<Component> lines = new ArrayList<>();
        int start = 0;
        int end;
        while ((end = findLineBreak(plainText, start)) < plainText.length()) {
            lines.add(styledText.slice(start, end));
            start = skipLineBreak(plainText, end);
        }
        lines.add(styledText.slice(start, plainText.length()));
        return lines;
    }

    /**
     * @return The number of lines {@link #splitLines(String)} would return, which is at least 1.
     */
    public static int countLines(@NotNull String text) {
        int lines = 1;
        int index = 0;
        while ((index = findLineBreak(text, index)) < text.length()) {
            index = skipLineBreak(text, index);
            lines++;
        }
        return lines;
    }

    /**
     * Converts all line breaks to {@code \n}.
     */
    @NotNull
    public static String normalizeLineBreaks(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isLineBreak(text.charAt(i)) && (text.charAt(i) != '\n')) return replaceLineBreaks(text, "\n");
        }
        return text;
    }

    @NotNull
    public static String replaceLineBreaks(@NotNull String text, @NotNull String replacement) {
        int lineBreak = findLineBreak(text, 0);
        if (lineBreak == text.length()) return text;
        StringBuilder result = new StringBuilder(text.length());
        int start = 0;
        while (lineBreak < text.length()) {
            result.append(text, start, lineBreak).append(replacement);
            start = skipLineBreak(text, lineBreak);
            lineBreak = findLineBreak(text, start);
        }
        return result.append(text, start, text.length()).toString();
    }

    /**
     * Puts all lines on a single one, with one space between them, for example for previews and logs. Removes the whitespace around every line and leaves out blank lines.
     */
    @NotNull
    public static String toSingleLine(@NotNull String text) {
        if (!containsLineBreak(text)) return text.strip();
        StringBuilder result = new StringBuilder(text.length());
        for (String line : splitLines(text)) {
            String content = line.strip();
            if (content.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(content);
        }
        return result.toString();
    }

    /**
     * Puts the indentation in front of every line that isn't blank. Line breaks stay the way they are.
     *
     * @param indentation For example some spaces, or {@code "> "} for a quote.
     */
    @NotNull
    public static String indent(@NotNull String text, @NotNull String indentation) {
        StringBuilder result = new StringBuilder(text.length() + indentation.length());
        int start = 0;
        while (start < text.length()) {
            int lineBreak = findLineBreak(text, start);
            int nextStart = skipLineBreak(text, lineBreak);
            if (!isBlank(text, start, lineBreak)) result.append(indentation);
            result.append(text, start, nextStart);
            start = nextStart;
        }
        return result.toString();
    }

    private static boolean isBlank(@NotNull String text, int start, int end) {
        for (int i = start; i < end; i++) {
            if (!Character.isWhitespace(text.charAt(i))) return false;
        }
        return true;
    }

    /**
     * @return The index of the next line break, or the length of the text if there is none.
     */
    private static int findLineBreak(@NotNull String text, int start) {
        int index = start;
        while ((index < text.length()) && !isLineBreak(text.charAt(index))) index++;
        return index;
    }

    /**
     * Accepts the same characters as {@code \R} in regular expressions.
     */
    private static boolean isLineBreak(char character) {
        return ((character >= '\n') && (character <= '\r')) || (character == '\u0085') || (character == '\u2028') || (character == '\u2029');
    }

    /**
     * @return The index after the line break. Windows uses two characters for one line break.
     */
    private static int skipLineBreak(@NotNull String text, int lineBreak) {
        return Math.min(text.length(), text.startsWith("\r\n", lineBreak) ? (lineBreak + 2) : (lineBreak + 1));
    }

}
