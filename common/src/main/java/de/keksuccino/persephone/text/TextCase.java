package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Converts text to a different case. The results are the same on every system. The default methods of Java use the language of the system instead, so {@code "ID".toLowerCase()}
 * doesn't give {@code id} on Turkish systems.<br>
 * Formatting codes like {@code §a} never change, and the text around them gets converted as if they weren't there. The cases for names in code leave them out.
 */
public enum TextCase {

    /** {@code HELLO WORLD} */
    UPPER,
    /** {@code hello world} */
    LOWER,
    /** {@code Hello World. It's Me} */
    TITLE,
    /** {@code Hello world. It's me} */
    SENTENCE,
    /** {@code hElLo WoRlD} */
    ALTERNATING,
    /** Swaps upper and lower case, so {@code Hello World} becomes {@code hELLO wORLD}. */
    TOGGLE,
    /** {@code hello_world} */
    SNAKE,
    /** {@code hello-world} */
    KEBAB,
    /** {@code HELLO_WORLD} */
    CONSTANT,
    /** {@code helloWorld} */
    CAMEL,
    /** {@code HelloWorld} */
    PASCAL;

    @NotNull
    public String convert(@NotNull String text) {
        return this.convert(text, false);
    }

    /**
     * @param ampersandCodes If codes like {@code &a} should count as formatting codes too, for text that gets converted with {@link FormattingCodes#fromAmpersands(String)} later.
     *                       That also affects normal text like {@code rock&roll}, because it contains the code {@code &r}. Upper case letters stay if they would become a code,
     *                       like in {@code R&B}.
     */
    @NotNull
    public String convert(@NotNull String text, boolean ampersandCodes) {
        return switch (this) {
            case UPPER, LOWER, TITLE, SENTENCE, ALTERNATING, TOGGLE -> this.convertLetters(text, ampersandCodes);
            case SNAKE, KEBAB, CONSTANT, CAMEL, PASCAL -> this.joinWords(splitWords(text, ampersandCodes));
        };
    }

    // ---------------------------------------- Normal Text ----------------------------------------

    /**
     * Converts everything in one pass, because the codes have to get read from the original text. Text that is already converted can look like it has other codes.
     */
    @NotNull
    private String convertLetters(@NotNull String text, boolean ampersandCodes) {
        StringBuilder result = new StringBuilder(text.length());
        boolean upperCase = (this != LOWER) && (this != ALTERNATING);
        boolean afterLetter = false;
        boolean sentenceEnded = false;
        for (int i = 0; i < text.length(); ) {
            if (isCodeAt(text, i, ampersandCodes)) {
                result.append(text, i, i + 2);
                i += 2;
                continue;
            }
            int character = text.codePointAt(i);
            i += Character.charCount(character);
            // Accents can be separate characters
            if (TextCleaner.isMark(character)) {
                result.appendCodePoint(character);
                continue;
            }
            // Also includes characters like Roman numerals, which have a case, but are no letters
            boolean letter = Character.isAlphabetic(character);
            if (!letter) {
                result.appendCodePoint(character);
            } else if (this == UPPER) {
                appendUpperCase(result, character);
            } else {
                if (this == TOGGLE) upperCase = Character.isLowerCase(character);
                if (upperCase) {
                    result.appendCodePoint(Character.toTitleCase(character));
                } else {
                    appendLowerCase(result, character, afterLetter, getNextCharacter(text, i, ampersandCodes), ampersandCodes);
                }
            }
            switch (this) {
                case TITLE -> {
                    // Digits count as start too, so there is no "2Nd". The apostrophe in words like "it's" doesn't start a new word.
                    if (letter || Character.isDigit(character)) {
                        upperCase = false;
                    } else if (!afterLetter || !isApostrophe(character)) {
                        upperCase = true;
                    }
                }
                case SENTENCE -> {
                    if (letter || Character.isDigit(character)) {
                        upperCase = false;
                        sentenceEnded = false;
                    } else if ((character == '.') || (character == '!') || (character == '?')) {
                        sentenceEnded = true;
                    } else if (sentenceEnded && Character.isWhitespace(character)) {
                        // Only with a space after it, because dots are also part of things like "1.5" and "example.com"
                        upperCase = true;
                    }
                }
                case ALTERNATING -> {
                    if (letter) upperCase = !upperCase;
                }
                default -> {
                }
            }
            afterLetter = letter;
        }
        return result.toString();
    }

    private static void appendUpperCase(@NotNull StringBuilder result, int character) {
        if (character < 0x80) {
            result.append((char) Character.toUpperCase(character));
        } else {
            // Some letters become multiple ones, for example "ß"
            result.append(Character.toString(character).toUpperCase(Locale.ROOT));
        }
    }

    private static void appendLowerCase(@NotNull StringBuilder result, int character, boolean afterLetter, int nextCharacter, boolean ampersandCodes) {
        int lowerCase = Character.toLowerCase(character);
        // The Greek sigma has a different form at the end of words
        if ((character == 'Σ') && afterLetter && !Character.isAlphabetic(nextCharacter)) lowerCase = 'ς';
        boolean createsCode = ampersandCodes && !result.isEmpty() && (result.charAt(result.length() - 1) == '&') && FormattingCodes.isCode(lowerCase);
        result.appendCodePoint(createsCode ? character : lowerCase);
    }

    // ---------------------------------------- Names in Code ----------------------------------------

    @NotNull
    private String joinWords(@NotNull List<String> words) {
        String separator = switch (this) {
            case SNAKE, CONSTANT -> "_";
            case KEBAB -> "-";
            default -> "";
        };
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            TextCase wordCase = switch (this) {
                case CONSTANT -> UPPER;
                case PASCAL -> TITLE;
                case CAMEL -> result.isEmpty() ? LOWER : TITLE;
                default -> LOWER;
            };
            if (!result.isEmpty()) result.append(separator);
            result.append(wordCase.convert(word));
        }
        return result.toString();
    }

    /**
     * Splits the text at everything that is no letter or digit, between letters and digits, and at case changes, so {@code parseXMLFile2} becomes {@code parse}, {@code XML},
     * {@code File} and {@code 2}. Apostrophes get left out without splitting the word.
     */
    @NotNull
    private static List<String> splitWords(@NotNull String text, boolean ampersandCodes) {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        int previous = 0;
        for (int i = skipCodes(text, 0, ampersandCodes); i < text.length(); ) {
            int character = text.codePointAt(i);
            i = skipCodes(text, i + Character.charCount(character), ampersandCodes);
            if (TextCleaner.isMark(character)) {
                if (!word.isEmpty() && !isEmojiMark(character)) word.appendCodePoint(character);
                continue;
            }
            if (isApostrophe(character)) continue;
            boolean wordCharacter = Character.isLetterOrDigit(character);
            if (!word.isEmpty() && (!wordCharacter || isWordStart(previous, character, getNextCharacter(text, i, ampersandCodes)))) {
                words.add(word.toString());
                word.setLength(0);
            }
            if (wordCharacter) word.appendCodePoint(character);
            previous = character;
        }
        if (!word.isEmpty()) words.add(word.toString());
        return words;
    }

    private static boolean isWordStart(int previous, int character, int next) {
        if (Character.isDigit(character) != Character.isDigit(previous)) return true;
        // The last upper case letter in a row belongs to the next word, like the F in "XMLFile"
        return Character.isUpperCase(character) && (Character.isLowerCase(previous) || (Character.isUpperCase(previous) && Character.isLowerCase(next)));
    }

    // ---------------------------------------- Characters ----------------------------------------

    /**
     * @return The next character that isn't part of a code or the character before it, or 0 at the end of the text.
     */
    private static int getNextCharacter(@NotNull String text, int index, boolean ampersandCodes) {
        int next = skipCodes(text, index, ampersandCodes);
        while (next < text.length()) {
            int character = text.codePointAt(next);
            if (!TextCleaner.isMark(character)) return character;
            next = skipCodes(text, next + Character.charCount(character), ampersandCodes);
        }
        return 0;
    }

    private static int skipCodes(@NotNull String text, int index, boolean ampersandCodes) {
        int next = index;
        while (isCodeAt(text, next, ampersandCodes)) next += 2;
        return next;
    }

    private static boolean isCodeAt(@NotNull String text, int index, boolean ampersandCodes) {
        return FormattingCodes.isCodeAt(text, index) || (ampersandCodes && FormattingCodes.isCodeAt(text, index, '&'));
    }

    static boolean isApostrophe(int character) {
        return (character == '\'') || (character == '’');
    }

    /**
     * @return If the character is one of the invisible ones that turn a digit into an emoji, like in "1️⃣".
     */
    private static boolean isEmojiMark(int character) {
        return ((character >= 0xFE00) && (character <= 0xFE0F)) || (Character.getType(character) == Character.ENCLOSING_MARK);
    }

}
