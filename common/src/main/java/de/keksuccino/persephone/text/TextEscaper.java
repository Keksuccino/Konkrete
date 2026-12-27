package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;

/**
 * Escapes special characters with backslashes, for example to save text with multiple lines in a single one. Reversing it always gives exactly the same text again.
 */
public final class TextEscaper {

    private static final char ESCAPE = '\\';
    private static final char QUOTE = '"';

    private TextEscaper() {
    }

    /**
     * Escapes line breaks ({@code \n} and {@code \r}), tabs and backslashes, so the text only has one line. Use {@link #unescape(String)} to reverse it.
     */
    @NotNull
    public static String escape(@NotNull String text) {
        return escape(text, "");
    }

    /**
     * Works like {@link #escape(String)}, but also puts a backslash in front of other characters.
     *
     * @param characters For example {@code "{}"}, to escape braces.
     * @throws IllegalArgumentException If one of the characters is a letter or digit, because {@code \n} would be a line break again.
     */
    @NotNull
    public static String escape(@NotNull String text, @NotNull String characters) {
        if (characters.chars().anyMatch(Character::isLetterOrDigit)) throw new IllegalArgumentException("Letters and digits can't get escaped: " + characters);
        StringBuilder result = null;
        int copiedUntil = 0;
        for (int i = 0; i < text.length(); ) {
            int character = text.codePointAt(i);
            int next = i + Character.charCount(character);
            int escaped = switch (character) {
                case '\n' -> 'n';
                case '\r' -> 'r';
                case '\t' -> 't';
                default -> character;
            };
            if ((escaped != character) || (character == ESCAPE) || (characters.indexOf(character) >= 0)) {
                if (result == null) result = new StringBuilder(text.length() + 16);
                result.append(text, copiedUntil, i).append(ESCAPE).appendCodePoint(escaped);
                copiedUntil = next;
            }
            i = next;
        }
        return (result != null) ? result.append(text, copiedUntil, text.length()).toString() : text;
    }

    /**
     * Reverses {@link #escape(String)} and {@link #escape(String, String)}. Backslashes in front of other letters and digits have no meaning, so they stay.
     */
    @NotNull
    public static String unescape(@NotNull String text) {
        int escape = text.indexOf(ESCAPE);
        if (escape < 0) return text;
        StringBuilder result = new StringBuilder(text.length());
        int copiedUntil = 0;
        // A backslash at the very end has nothing to escape
        while ((escape >= 0) && (escape < (text.length() - 1))) {
            char escaped = text.charAt(escape + 1);
            result.append(text, copiedUntil, escape);
            switch (escaped) {
                case 'n' -> result.append('\n');
                case 'r' -> result.append('\r');
                case 't' -> result.append('\t');
                default -> {
                    if (Character.isLetterOrDigit(escaped)) result.append(ESCAPE);
                    result.append(escaped);
                }
            }
            copiedUntil = escape + 2;
            escape = text.indexOf(ESCAPE, copiedUntil);
        }
        return result.append(text, copiedUntil, text.length()).toString();
    }

    /**
     * Puts double quotes around the text and a backslash in front of all quotes and backslashes in it. Use {@link #unquote(String)} to reverse it.
     * Line breaks stay, so combine it with {@link #escape(String)} if the text has to be on a single line.
     */
    @NotNull
    public static String quote(@NotNull String text) {
        StringBuilder result = new StringBuilder(text.length() + 16).append(QUOTE);
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if ((character == QUOTE) || (character == ESCAPE)) result.append(ESCAPE);
            result.append(character);
        }
        return result.append(QUOTE).toString();
    }

    /**
     * Reverses {@link #quote(String)}. Only {@code \"} and {@code \\} have a meaning in quoted text, all other backslashes stay.
     * So Windows paths that people put in quotes themselves work, except for the two backslashes of network paths, and a backslash right in front of the last quote.
     *
     * @return The text itself if it isn't completely inside of one pair of double quotes, so for example also for {@code "a" and "b"}.
     */
    @NotNull
    public static String unquote(@NotNull String text) {
        int end = text.length() - 1;
        if ((end < 1) || (text.charAt(0) != QUOTE)) return text;
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 1; i < end; i++) {
            if (isQuoteEscape(text, i)) {
                // This is the case if the last quote belongs to the content, so the real one is missing
                if (++i == end) return text;
            } else if (text.charAt(i) == QUOTE) {
                return text;
            }
            result.append(text.charAt(i));
        }
        return (text.charAt(end) == QUOTE) ? result.toString() : text;
    }

    /**
     * @return If there is a backslash at the index that escapes the next character inside of quotes.
     */
    static boolean isQuoteEscape(@NotNull String text, int index) {
        if ((text.charAt(index) != ESCAPE) || ((index + 1) >= text.length())) return false;
        char next = text.charAt(index + 1);
        return (next == QUOTE) || (next == ESCAPE);
    }

}
