package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits text at separators, which are always plain text and never regular expressions. All lists are new and can get changed.<br>
 * Use {@link TextLines#splitLines(String)} to split text at its line breaks.
 */
public final class TextSplitter {

    private static final char ESCAPE = '\\';
    private static final char QUOTE = '"';

    private TextSplitter() {
    }

    /**
     * Splits the text at every separator and keeps everything between them, also empty parts. An empty separator doesn't split the text.
     *
     * @return At least one part.
     */
    @NotNull
    public static List<String> split(@NotNull String text, @NotNull String separator) {
        return split(text, separator, false, false, Integer.MAX_VALUE);
    }

    /**
     * Works like {@link #split(String, String)}, but the last part keeps the rest of the text, together with all separators in it.
     *
     * @throws IllegalArgumentException If the text can't have at least one part.
     */
    @NotNull
    public static List<String> split(@NotNull String text, @NotNull String separator, int maxParts) {
        if (maxParts < 1) throw new IllegalArgumentException("The text needs at least one part: " + maxParts);
        return split(text, separator, false, false, maxParts);
    }

    /**
     * Splits the text, removes the whitespace around the parts, and leaves out the ones that are empty then. Made for lists that people write, like {@code a, b,, c}.
     */
    @NotNull
    public static List<String> splitTrimmed(@NotNull String text, @NotNull String separator) {
        return split(text, separator, true, true, Integer.MAX_VALUE);
    }

    /**
     * Works like {@link #split(String, String)}.
     *
     * @param trimParts If the whitespace around the parts should get removed.
     * @param skipEmptyParts If empty parts should get left out, after trimming them. The list can be empty then.
     */
    @NotNull
    public static List<String> split(@NotNull String text, @NotNull String separator, boolean trimParts, boolean skipEmptyParts) {
        return split(text, separator, trimParts, skipEmptyParts, Integer.MAX_VALUE);
    }

    @NotNull
    private static List<String> split(@NotNull String text, @NotNull String separator, boolean trimParts, boolean skipEmptyParts, int maxParts) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        int end = separator.isEmpty() ? -1 : text.indexOf(separator);
        while ((end >= 0) && (parts.size() < (maxParts - 1))) {
            addPart(parts, text.substring(start, end), trimParts, skipEmptyParts);
            start = end + separator.length();
            end = text.indexOf(separator, start);
        }
        addPart(parts, text.substring(start), trimParts, skipEmptyParts);
        return parts;
    }

    private static void addPart(@NotNull List<String> parts, @NotNull String part, boolean trim, boolean skipEmpty) {
        String finalPart = trim ? part.strip() : part;
        if (!skipEmpty || !finalPart.isEmpty()) parts.add(finalPart);
    }

    /**
     * Splits the text at the first separator, so {@code url=a=b} becomes {@code url} and {@code a=b}.
     *
     * @return NULL if the text doesn't contain the separator.
     */
    @Nullable
    public static KeyValue splitKeyValue(@NotNull String text, @NotNull String separator) {
        int index = text.indexOf(separator);
        return (index >= 0) ? new KeyValue(text.substring(0, index), text.substring(index + separator.length())) : null;
    }

    /**
     * Splits the text at all separators that are not inside of double quotes, so {@code a,"b,c"} becomes {@code a} and {@code b,c}.
     * The quotes get removed. Inside of them, {@code \"} is a quote and {@code \\} is a backslash, like in {@link TextEscaper#quote(String)}.
     * All other backslashes stay, see {@link TextEscaper#unquote(String)} for what that means for Windows paths. If the last quote is missing, everything until the end belongs to the part.
     *
     * @return At least one part. Empty parts stay.
     * @throws IllegalArgumentException If the separator is a quote.
     */
    @NotNull
    public static List<String> splitQuoted(@NotNull String text, char separator) {
        if (separator == QUOTE) throw new IllegalArgumentException("A quote can't be the separator, because it protects the separators");
        return splitQuoted(text, separator, false);
    }

    /**
     * Splits text into arguments like a command line, so {@code copy "my file.txt"  backup} becomes {@code copy}, {@code my file.txt} and {@code backup}.
     * Works like {@link #splitQuoted(String, char)}, but splits at any amount of whitespace. Arguments only are empty if they are written as {@code ""}.
     */
    @NotNull
    public static List<String> splitArguments(@NotNull String text) {
        return splitQuoted(text, ' ', true);
    }

    @NotNull
    private static List<String> splitQuoted(@NotNull String text, char separator, boolean arguments) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        boolean inQuotes = false;
        // Arguments can have multiple spaces between them, so there only is an argument after a quote or another character
        boolean hasPart = !arguments;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (inQuotes && TextEscaper.isQuoteEscape(text, i)) {
                part.append(text.charAt(++i));
            } else if (character == QUOTE) {
                inQuotes = !inQuotes;
                hasPart = true;
            } else if (!inQuotes && (arguments ? Character.isWhitespace(character) : (character == separator))) {
                if (hasPart) parts.add(part.toString());
                part.setLength(0);
                hasPart = !arguments;
            } else {
                part.append(character);
                hasPart = true;
            }
        }
        if (hasPart) parts.add(part.toString());
        return parts;
    }

    /**
     * Splits the text at all separators without a backslash in front of them, so {@code a\,b,c} becomes {@code a,b} and {@code c}.
     * A double backslash is a normal one, and backslashes in front of other characters stay. Reverses {@link #joinEscaped(Iterable, char)}.
     *
     * @return At least one part. Empty parts stay.
     * @throws IllegalArgumentException If the separator is a backslash.
     */
    @NotNull
    public static List<String> splitEscaped(@NotNull String text, char separator) {
        checkSeparator(separator);
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            char next = ((i + 1) < text.length()) ? text.charAt(i + 1) : 0;
            if ((character == ESCAPE) && ((i + 1) < text.length()) && ((next == separator) || (next == ESCAPE))) {
                part.append(next);
                i++;
            } else if (character == separator) {
                parts.add(part.toString());
                part.setLength(0);
            } else {
                part.append(character);
            }
        }
        parts.add(part.toString());
        return parts;
    }

    /**
     * Joins the parts and puts a backslash in front of all separators and backslashes in them, so {@link #splitEscaped(String, char)} gives the same parts again,
     * no matter what they contain. The only exception is an empty list, which is the same as a list with one empty part.
     *
     * @throws IllegalArgumentException If the separator is a backslash.
     */
    @NotNull
    public static String joinEscaped(@NotNull Iterable<String> parts, char separator) {
        checkSeparator(separator);
        StringBuilder result = new StringBuilder();
        boolean first = true;
        for (String part : parts) {
            if (!first) result.append(separator);
            first = false;
            for (int i = 0; i < part.length(); i++) {
                char character = part.charAt(i);
                if ((character == separator) || (character == ESCAPE)) result.append(ESCAPE);
                result.append(character);
            }
        }
        return result.toString();
    }

    private static void checkSeparator(char separator) {
        if (separator == ESCAPE) throw new IllegalArgumentException("A backslash can't be the separator, because it escapes the separators");
    }

    /**
     * The two parts of a text that got split once.
     */
    public record KeyValue(@NotNull String key, @NotNull String value) {

        /**
         * @return Both parts without the whitespace around them, for text like {@code key = value}.
         */
        @NotNull
        public KeyValue strip() {
            return new KeyValue(this.key.strip(), this.value.strip());
        }

    }

}
