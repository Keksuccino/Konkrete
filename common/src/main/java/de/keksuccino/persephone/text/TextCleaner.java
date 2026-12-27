package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Cleans up text that comes from users, files or the internet.<br>
 * Use {@link de.keksuccino.persephone.file.PathUtils#sanitizeFileName(String)} for file names, and {@link FormattingCodes#removeCodes(String)} for formatting codes.
 */
public final class TextCleaner {

    /**
     * Everything that normal text can show, plus line breaks and tabs. The forbidden ones are, in this order: control characters, soft hyphens, characters that change the
     * text direction or have no width, empty Korean letters, and broken halves of characters like emojis. The zero-width joiners (200C and 200D) are allowed, because emojis and
     * some languages need them.
     */
    private static final CharacterFilter VISIBLE_CHARACTERS = CharacterFilter.forbidding("")
            .withoutRange(0x00, 0x1F).withoutRange(0x7F, 0x9F).with("\n\r\t")
            .without("\u00AD\u061C\u180E\u200B\u200E\u200F\uFEFF\u3164\uFFA0").withoutRange(0x202A, 0x202E).withoutRange(0x2060, 0x206F)
            .withoutRange(Character.MIN_SURROGATE, Character.MAX_SURROGATE);

    private TextCleaner() {
    }

    /**
     * Turns all whitespace between words into a single space, also line breaks, tabs and non-breaking spaces, and removes it at both ends.
     */
    @NotNull
    public static String collapseWhitespace(@NotNull String text) {
        StringBuilder result = new StringBuilder(text.length());
        boolean needsSpace = false;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (Character.isWhitespace(character) || Character.isSpaceChar(character)) {
                needsSpace = !result.isEmpty();
                continue;
            }
            if (needsSpace) result.append(' ');
            needsSpace = false;
            result.append(character);
        }
        return result.toString();
    }

    /**
     * Removes characters that can't be seen, but still cause problems: control characters (except for line breaks and tabs), spaces without a width, characters that change
     * the text direction, empty Korean letters, and broken halves of emojis. Text that looks the same can be different because of them, and they can make names look empty.
     * The invisible characters that connect emojis and some letters stay, so this doesn't make it safe to compare names that somebody wants to fake.
     */
    @NotNull
    public static String removeInvisibleCharacters(@NotNull String text) {
        return VISIBLE_CHARACTERS.filter(text);
    }

    /**
     * Replaces special Latin and Greek letters with their basic ones, so {@code Crème Brûlée} becomes {@code Creme Brulee} and {@code Straße} becomes {@code Strasse}.
     * Letters of other alphabets stay, because there the marks change what the letters mean.
     */
    @NotNull
    public static String removeAccents(@NotNull String text) {
        if (isAscii(text)) return text;
        // Splits letters with accents into the letter and its accents
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder result = new StringBuilder(decomposed.length());
        boolean changed = false;
        boolean afterRemovableLetter = false;
        for (int i = 0; i < decomposed.length(); i++) {
            char character = decomposed.charAt(i);
            if ((character >= '\u0300') && (character <= '\u036F')) {
                if (afterRemovableLetter) {
                    changed = true;
                } else {
                    result.append(character);
                }
                continue;
            }
            Character.UnicodeScript script = Character.UnicodeScript.of(character);
            afterRemovableLetter = (script == Character.UnicodeScript.LATIN) || (script == Character.UnicodeScript.GREEK);
            String basicLetters = getBasicLetters(character);
            if (basicLetters != null) {
                result.append(basicLetters);
                changed = true;
            } else {
                result.append(character);
            }
        }
        // Puts the letters of all other languages together again
        return changed ? Normalizer.normalize(result, Normalizer.Form.NFC) : text;
    }

    /**
     * Unicode has no basic form for these letters.
     */
    @Nullable
    private static String getBasicLetters(char character) {
        return switch (character) {
            case 'ß' -> "ss";
            case 'ẞ' -> "SS";
            case 'ſ' -> "s";
            case 'æ' -> "ae";
            case 'Æ' -> "AE";
            case 'œ' -> "oe";
            case 'Œ' -> "OE";
            case 'ø' -> "o";
            case 'Ø' -> "O";
            case 'đ', 'ð' -> "d";
            case 'Đ', 'Ð' -> "D";
            case 'þ' -> "th";
            case 'Þ' -> "TH";
            case 'ł' -> "l";
            case 'Ł' -> "L";
            case 'ħ' -> "h";
            case 'Ħ' -> "H";
            case 'ŧ' -> "t";
            case 'Ŧ' -> "T";
            case 'ı' -> "i";
            case 'ŋ' -> "n";
            case 'Ŋ' -> "N";
            case 'ə' -> "e";
            case 'Ə' -> "E";
            case 'ĳ' -> "ij";
            case 'Ĳ' -> "IJ";
            case 'ﬁ' -> "fi";
            case 'ﬂ' -> "fl";
            default -> null;
        };
    }

    /**
     * Turns text into an ID, like {@code Tim's Crème Brûlée!} into {@code tims_creme_brulee}. See {@link #toSlug(String, char)}.
     */
    @NotNull
    public static String toSlug(@NotNull String text) {
        return toSlug(text, '_');
    }

    /**
     * Turns text into something that works as ID and as part of file names, URLs and resource locations: only {@code a-z}, {@code 0-9} and single separators between the words.
     *
     * @return Empty if the text has no Latin letters and no digits, for example because it is Chinese. Use {@link StringUtils#defaultIfBlank(String, String)} for a fallback.
     */
    @NotNull
    public static String toSlug(@NotNull String text, char separator) {
        String basicText = removeAccents(FormattingCodes.removeCodes(text)).toLowerCase(Locale.ROOT);
        StringBuilder slug = new StringBuilder(basicText.length());
        boolean needsSeparator = false;
        for (int i = 0; i < basicText.length(); i++) {
            char character = basicText.charAt(i);
            if (((character >= 'a') && (character <= 'z')) || ((character >= '0') && (character <= '9'))) {
                if (needsSeparator) slug.append(separator);
                needsSeparator = false;
                slug.append(character);
            } else if (!TextCase.isApostrophe(character)) {
                needsSeparator = !slug.isEmpty();
            }
        }
        return slug.toString();
    }

    /**
     * @return If the character belongs to the letter before it, for example as accent or vowel.
     */
    static boolean isMark(int character) {
        int type = Character.getType(character);
        return (type == Character.NON_SPACING_MARK) || (type == Character.COMBINING_SPACING_MARK) || (type == Character.ENCLOSING_MARK);
    }

    static boolean isAscii(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 0x80) return false;
        }
        return true;
    }

}
