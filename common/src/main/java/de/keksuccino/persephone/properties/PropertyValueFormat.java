package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.NotNull;

/**
 * How values look inside of property files. Every property has to fit in one line, and a line that ends with an opening bracket starts a new container, so both need an own spelling.
 *
 * <p><b>Fragile:</b> Both spellings are part of the save format of many existing files, so they must never change.</p>
 */
final class PropertyValueFormat {

    private static final String LINE_BREAK = "%%!serialized_property_newline!%%";
    /**
     * Gets added to values that end with an opening bracket, so the line doesn't end with the bracket. This invisible character (zero width non-joiner) is no space for the format,
     * and Minecraft's font draws it with a width of 0. Because of that, programs that read the format, but don't know about this character, still load
     * the whole file, and show such values almost unchanged.
     */
    private static final char BRACKET_GUARD = '\u200C';

    private PropertyValueFormat() {
    }

    /**
     * Turns all kinds of line breaks into {@code \n}, including the ones from files, because that's how the value would look after saving and loading it.
     */
    @NotNull
    static String normalize(@NotNull String value) {
        return value.replace("\r\n", "\n").replace('\r', '\n').replace(LINE_BREAK, "\n");
    }

    /**
     * @param value a value that went through {@link #normalize(String)}
     */
    static void write(@NotNull StringBuilder target, @NotNull String value) {
        int start = target.length();
        int copied = 0;
        for (int lineBreak = value.indexOf('\n'); lineBreak >= 0; lineBreak = value.indexOf('\n', copied)) {
            target.append(value, copied, lineBreak).append(LINE_BREAK);
            copied = lineBreak + 1;
        }
        target.append(value, copied, value.length());
        if (endsWithBracket(target, start)) target.append(BRACKET_GUARD);
    }

    /**
     * The exact opposite of {@link #write(StringBuilder, String)}. The guard only gets removed where writing adds it, so values that already have this character stay the same.
     */
    @NotNull
    static String read(@NotNull String text) {
        int last = text.length() - 1;
        String value = ((last >= 0) && (text.charAt(last) == BRACKET_GUARD) && endsWithBracket(text, 0)) ? text.substring(0, last) : text;
        return value.replace(LINE_BREAK, "\n");
    }

    private static boolean endsWithBracket(@NotNull CharSequence text, int start) {
        for (int i = text.length() - 1; i >= start; i--) {
            char character = text.charAt(i);
            if ((character != BRACKET_GUARD) && !isSpace(character)) return character == '{';
        }
        return false;
    }

    /**
     * The regular expression {@code [\p{Z}\s]}. Unlike {@link Character#isWhitespace(char)}, it includes spaces that don't allow line breaks, and leaves out the invisible separators of ASCII.
     */
    static boolean isSpace(char character) {
        if (character < 0x80) return (character == ' ') || ((character >= '\t') && (character <= '\r'));
        return Character.isSpaceChar(character);
    }

}
