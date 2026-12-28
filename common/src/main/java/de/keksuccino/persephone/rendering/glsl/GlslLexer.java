package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits GLSL code into tokens. No method here ever changes the length of the code or its line breaks, so positions and line numbers stay correct in all results.
 */
final class GlslLexer {

    private GlslLexer() {
    }

    /**
     * Comments are no tokens. Numbers with a dot are three tokens, and everything that is no word and no number is one token per character.
     */
    @NotNull
    static List<Token> tokenize(@NotNull String code) {
        String masked = maskComments(code);
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        while (i < masked.length()) {
            char c = masked.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            int start = i++;
            if (isWordStart(c)) {
                while ((i < masked.length()) && isWordPart(masked.charAt(i))) i++;
                tokens.add(new Token(masked.substring(start, i), start, i, Type.WORD));
            } else if (Character.isDigit(c)) {
                while ((i < masked.length()) && Character.isDigit(masked.charAt(i))) i++;
                tokens.add(new Token(masked.substring(start, i), start, i, Type.NUMBER));
            } else {
                tokens.add(new Token(String.valueOf(c), start, i, Type.SYMBOL));
            }
        }
        return tokens;
    }

    /**
     * Replaces comments with spaces, and also quoted text, which only exists in messages of {@code #error}. Quotes end with their line, because the apostrophe of a "can't" has no second one.
     */
    @NotNull
    static String maskComments(@NotNull String code) {
        char[] masked = code.toCharArray();
        boolean lineComment = false;
        boolean blockComment = false;
        char quote = 0;
        for (int i = 0; i < masked.length; i++) {
            char c = masked[i];
            char next = ((i + 1) < masked.length) ? masked[i + 1] : 0;
            if (c == '\n') {
                lineComment = false;
                quote = 0;
            } else if (lineComment) {
                masked[i] = ' ';
            } else if (blockComment) {
                masked[i] = ' ';
                if ((c == '*') && (next == '/')) {
                    masked[++i] = ' ';
                    blockComment = false;
                }
            } else if (quote != 0) {
                masked[i] = ' ';
                if ((c == '\\') && (next != 0)) {
                    i++;
                    if (next != '\n') masked[i] = ' ';
                } else if (c == quote) {
                    quote = 0;
                }
            } else if ((c == '/') && ((next == '/') || (next == '*'))) {
                masked[i] = ' ';
                masked[++i] = ' ';
                lineComment = next == '/';
                blockComment = next == '*';
            } else if ((c == '"') || (c == '\'')) {
                masked[i] = ' ';
                quote = c;
            }
        }
        return new String(masked);
    }

    @NotNull
    static String blank(@NotNull String code, @NotNull List<Range> ranges) {
        if (ranges.isEmpty()) return code;
        char[] result = code.toCharArray();
        for (Range range : ranges) {
            for (int i = range.start(); i < range.end(); i++) {
                if (result[i] != '\n') result[i] = ' ';
            }
        }
        return new String(result);
    }

    static boolean containsWord(@NotNull String maskedCode, @NotNull String word) {
        return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(word) + "(?![A-Za-z0-9_])").matcher(maskedCode).find();
    }

    /**
     * Finds the bracket that closes the one at the given index.
     *
     * @return -1 if it never gets closed.
     */
    static int findClosing(@NotNull List<Token> tokens, int openingIndex, @NotNull String opening, @NotNull String closing) {
        int depth = 0;
        for (int i = openingIndex; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.is(opening)) {
                depth++;
            } else if (token.is(closing) && (--depth == 0)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * True if the position is in a line that starts with a {@code #}, or in one that continues such a line.
     */
    static boolean isInDirective(@NotNull String code, int position) {
        int lineStart = code.lastIndexOf('\n', Math.max(0, position - 1)) + 1;
        while ((lineStart >= 2) && (code.charAt(lineStart - 2) == '\\')) {
            lineStart = code.lastIndexOf('\n', lineStart - 2) + 1;
        }
        for (int i = lineStart; i < position; i++) {
            char c = code.charAt(i);
            if (!Character.isWhitespace(c)) return c == '#';
        }
        return false;
    }

    static int countLineBreaks(@NotNull CharSequence text, int end) {
        int count = 0;
        for (int i = 0; i < end; i++) {
            if (text.charAt(i) == '\n') count++;
        }
        return count;
    }

    static boolean isWordStart(char c) {
        return (c == '_') || Character.isLetter(c);
    }

    static boolean isWordPart(char c) {
        return (c == '_') || Character.isLetterOrDigit(c);
    }

    enum Type {
        WORD,
        NUMBER,
        SYMBOL
    }

    /**
     * @param end The position after the last character.
     */
    record Token(@NotNull String text, int start, int end, @NotNull Type type) {

        boolean is(@NotNull String text) {
            return this.text.equals(text);
        }

        boolean isWord() {
            return this.type == Type.WORD;
        }

    }

    /**
     * @param end The position after the last character.
     */
    record Range(int start, int end) {
    }

}
