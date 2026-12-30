package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;

/**
 * The smallest piece of a style sheet.
 *
 * @param text The name of a word, a function (without its bracket), an at-rule (without the at sign) or a hash (without the number sign), the content of a string, the unit of a number, or a single character.
 * @param number Only for {@link Type#NUMBER}, {@link Type#PERCENTAGE} and {@link Type#DIMENSION}.
 * @param flag For a hash, if it can be the name of an ID, so it isn't only a color. For numbers, if they are whole ones.
 */
record CssToken(@NotNull Type type, @NotNull String text, double number, boolean flag) {

    CssToken(@NotNull Type type, @NotNull String text) {
        this(type, text, 0.0, false);
    }

    boolean is(@NotNull Type type) {
        return this.type == type;
    }

    /**
     * If it's this single character.
     */
    boolean isDelimiter(char character) {
        return (this.type == Type.DELIMITER) && (this.text.charAt(0) == character);
    }

    /**
     * If it's this word. Words of CSS don't care about upper and lower case.
     *
     * @param word In lower case.
     */
    boolean isWord(@NotNull String word) {
        return (this.type == Type.WORD) && this.text.equalsIgnoreCase(word);
    }

    /**
     * If something starts here that goes on until its closing bracket.
     */
    boolean opensBlock() {
        return (this.type == Type.FUNCTION) || (this.type == Type.OPEN_ROUND) || (this.type == Type.OPEN_SQUARE) || (this.type == Type.OPEN_CURLY);
    }

    /**
     * The kinds of tokens, a bit simplified.
     */
    enum Type {

        WORD,
        /** A word with an opening bracket directly behind it. */
        FUNCTION,
        AT_RULE,
        HASH,
        STRING,
        /** An address, or a string without an end. Nothing here can use them. */
        UNUSABLE,
        NUMBER,
        PERCENTAGE,
        /** A number with a unit. */
        DIMENSION,
        SPACE,
        COLON,
        SEMICOLON,
        COMMA,
        OPEN_ROUND,
        CLOSE_ROUND,
        OPEN_SQUARE,
        CLOSE_SQUARE,
        OPEN_CURLY,
        CLOSE_CURLY,
        /** Any other character. */
        DELIMITER,
        /** Behind the last token. */
        END

    }

}
