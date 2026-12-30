package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.CssToken.Type;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits a style sheet into tokens (CSS Syntax Module Level 3, section 4). Comments disappear. The end of an HTML comment can't be in a WebVTT file, because an arrow ends the block.
 */
final class CssTokenizer {

    private static final int END = -1;
    /** Larger numbers only exist in broken style sheets, and calculating with them would give infinite sizes. */
    private static final double MAX_NUMBER = 1.0E7;

    private final String text;
    private int position;
    private final List<CssToken> tokens = new ArrayList<>();

    private CssTokenizer(@NotNull String text) {
        this.text = text;
    }

    @NotNull
    static List<CssToken> split(@NotNull String text) {
        CssTokenizer tokenizer = new CssTokenizer(text);
        while (tokenizer.position < text.length()) tokenizer.readToken();
        return tokenizer.tokens;
    }

    private int peek(int distance) {
        int index = this.position + distance;
        return (index < this.text.length()) ? this.text.charAt(index) : END;
    }

    private void add(@NotNull Type type, @NotNull String text) {
        this.tokens.add(new CssToken(type, text));
    }

    private void readToken() {
        int character = this.peek(0);
        if (isSpace(character)) {
            while (isSpace(this.peek(0))) this.position++;
            this.add(Type.SPACE, " ");
        } else if ((character == '/') && (this.peek(1) == '*')) {
            int end = this.text.indexOf("*/", this.position + 2);
            this.position = (end < 0) ? this.text.length() : (end + 2);
        } else if ((character == '"') || (character == '\'')) {
            this.readString();
        } else if (this.startsNumber(0)) {
            this.readNumber();
        } else if (this.startsWord(0)) {
            this.readWord();
        } else if ((character == '#') && (isNameCharacter(this.peek(1)) || this.isEscape(1))) {
            this.position++;
            boolean id = this.startsWord(0);
            this.tokens.add(new CssToken(Type.HASH, this.readName(), 0.0, id));
        } else if ((character == '@') && this.startsWord(1)) {
            this.position++;
            this.add(Type.AT_RULE, this.readName());
        } else if (this.text.startsWith("<!--", this.position)) {
            this.position += 4;
        } else {
            this.readCharacter((char) character);
        }
    }

    private void readCharacter(char character) {
        this.position++;
        Type type = switch (character) {
            case ':' -> Type.COLON;
            case ';' -> Type.SEMICOLON;
            case ',' -> Type.COMMA;
            case '(' -> Type.OPEN_ROUND;
            case ')' -> Type.CLOSE_ROUND;
            case '[' -> Type.OPEN_SQUARE;
            case ']' -> Type.CLOSE_SQUARE;
            case '{' -> Type.OPEN_CURLY;
            case '}' -> Type.CLOSE_CURLY;
            default -> Type.DELIMITER;
        };
        this.add(type, String.valueOf(character));
    }

    static boolean isSpace(int character) {
        return (character == ' ') || (character == '\t') || (character == '\n') || (character == '\r') || (character == '\f');
    }

    private static boolean isDigit(int character) {
        return (character >= '0') && (character <= '9');
    }

    private static boolean isNameStart(int character) {
        return (((character | 0x20) >= 'a') && ((character | 0x20) <= 'z')) || (character == '_') || (character >= 0x80);
    }

    private static boolean isNameCharacter(int character) {
        return isNameStart(character) || isDigit(character) || (character == '-');
    }

    private boolean isEscape(int distance) {
        int next = this.peek(distance + 1);
        return (this.peek(distance) == '\\') && (next != '\n') && (next != '\r') && (next != '\f') && (next != END);
    }

    private boolean startsWord(int distance) {
        if (this.peek(distance) != '-') return isNameStart(this.peek(distance)) || this.isEscape(distance);
        return isNameStart(this.peek(distance + 1)) || (this.peek(distance + 1) == '-') || this.isEscape(distance + 1);
    }

    private boolean startsNumber(int distance) {
        if ((this.peek(distance) == '+') || (this.peek(distance) == '-')) distance++;
        if (this.peek(distance) == '.') distance++;
        return isDigit(this.peek(distance));
    }

    @NotNull
    private String readName() {
        StringBuilder name = new StringBuilder();
        while (true) {
            if (isNameCharacter(this.peek(0))) {
                name.append(this.text.charAt(this.position++));
            } else if (this.isEscape(0)) {
                this.position++;
                this.readEscape(name);
            } else {
                return name.toString();
            }
        }
    }

    /**
     * Reads what stands behind a backslash: up to six hexadecimal digits, or a character that would have a meaning without it.
     */
    private void readEscape(@NotNull StringBuilder target) {
        int number = 0;
        int digits = 0;
        for (; digits < 6; digits++, this.position++) {
            int digit = (this.peek(0) < 0x80) ? Character.digit(this.peek(0), 16) : -1;
            if (digit < 0) break;
            number = (number << 4) | digit;
        }
        if (digits == 0) {
            target.append(this.text.charAt(this.position++));
            return;
        }
        if ((this.peek(0) == '\r') && (this.peek(1) == '\n')) this.position++;
        if (isSpace(this.peek(0))) this.position++;
        boolean valid = (number != 0) && (number <= Character.MAX_CODE_POINT) && ((number < Character.MIN_SURROGATE) || (number > Character.MAX_SURROGATE));
        target.appendCodePoint(valid ? number : 0xFFFD);
    }

    private void readString() {
        char quote = this.text.charAt(this.position++);
        StringBuilder content = new StringBuilder();
        while (this.position < this.text.length()) {
            char character = this.text.charAt(this.position);
            if (character == quote) {
                this.position++;
                break;
            }
            if ((character == '\n') || (character == '\r') || (character == '\f')) {
                this.add(Type.UNUSABLE, "");
                return;
            }
            this.position++;
            if (character != '\\') {
                content.append(character);
            } else if (this.position < this.text.length()) {
                // A line break behind a backslash isn't part of the string
                if (this.peek(0) == '\n') {
                    this.position++;
                } else {
                    this.readEscape(content);
                }
            }
        }
        this.add(Type.STRING, content.toString());
    }

    private void readNumber() {
        int start = this.position;
        boolean whole = true;
        if ((this.peek(0) == '+') || (this.peek(0) == '-')) this.position++;
        while (isDigit(this.peek(0))) this.position++;
        if ((this.peek(0) == '.') && isDigit(this.peek(1))) {
            whole = false;
            this.position++;
            while (isDigit(this.peek(0))) this.position++;
        }
        boolean signedExponent = ((this.peek(1) == '+') || (this.peek(1) == '-')) && isDigit(this.peek(2));
        if (((this.peek(0) | 0x20) == 'e') && (isDigit(this.peek(1)) || signedExponent)) {
            whole = false;
            this.position += 2;
            while (isDigit(this.peek(0))) this.position++;
        }
        double number = Math.max(-MAX_NUMBER, Math.min(MAX_NUMBER, Double.parseDouble(this.text.substring(start, this.position))));
        if (this.startsWord(0)) {
            this.tokens.add(new CssToken(Type.DIMENSION, this.readName(), number, whole));
        } else if (this.peek(0) == '%') {
            this.position++;
            this.tokens.add(new CssToken(Type.PERCENTAGE, "%", number, whole));
        } else {
            this.tokens.add(new CssToken(Type.NUMBER, "", number, whole));
        }
    }

    private void readWord() {
        String name = this.readName();
        if (this.peek(0) != '(') {
            this.add(Type.WORD, name);
            return;
        }
        this.position++;
        if (name.equalsIgnoreCase("url")) {
            int first = 0;
            while (isSpace(this.peek(first))) first++;
            // With quotes, it's a normal function
            if ((this.peek(first) != '"') && (this.peek(first) != '\'')) {
                this.skipAddress();
                return;
            }
        }
        this.add(Type.FUNCTION, name);
    }

    private void skipAddress() {
        while ((this.position < this.text.length()) && (this.peek(0) != ')')) this.position += this.isEscape(0) ? 2 : 1;
        this.position = Math.min(this.position + 1, this.text.length());
        this.add(Type.UNUSABLE, "");
    }

}
