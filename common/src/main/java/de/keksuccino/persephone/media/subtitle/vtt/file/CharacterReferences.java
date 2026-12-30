package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.Charset;

/**
 * Reads character references like {@code &amp;}, {@code &#39;} and {@code &#x2068;} with the rules of HTML (section 13.2.5.72 and the ones after it) for normal text.<br><br>
 *
 * Usage: {@link #read}, then {@link #getEnd()} tells where the text goes on.
 */
final class CharacterReferences {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final String REPLACEMENT = "\uFFFD";
    /** What isn't a character that any other one could be equal to. */
    static final int NO_CHARACTER = -1;

    private int end;

    /**
     * Reads the reference that starts at an ampersand.
     *
     * @param position Of the ampersand.
     * @param terminator If this character follows directly, the ampersand is just an ampersand. {@link #NO_CHARACTER} if there is no such character.
     * @return NULL if it isn't a reference. Then the ampersand itself is part of the text, and it goes on behind it.
     */
    @Nullable
    String read(@NotNull String text, int position, int terminator) {
        int start = position + 1;
        if ((start >= text.length()) || (text.charAt(start) == terminator)) return null;
        char first = text.charAt(start);
        if (first == '#') return this.readNumber(text, start + 1);
        return (isLetter(first) || isDigit(first)) ? this.readName(text, start) : null;
    }

    /**
     * Where the text goes on after the last reference that {@link #read} has found.
     */
    int getEnd() {
        return this.end;
    }

    private static boolean isLetter(char character) {
        return ((character | 0x20) >= 'a') && ((character | 0x20) <= 'z');
    }

    private static boolean isDigit(char character) {
        return (character >= '0') && (character <= '9');
    }

    /**
     * The longest name wins. A few old names also work without a semicolon, even if more letters follow.
     */
    @Nullable
    private String readName(String text, int start) {
        int limit = Math.min(text.length(), start + NamedReferences.MAX_LENGTH);
        int nameEnd = start;
        while ((nameEnd < limit) && (isLetter(text.charAt(nameEnd)) || isDigit(text.charAt(nameEnd)))) nameEnd++;
        if ((nameEnd < limit) && (text.charAt(nameEnd) == ';')) {
            String name = text.substring(start, nameEnd + 1);
            String characters = findCommon(name);
            if (characters == null) characters = NamedReferences.find(name);
            if (characters != null) {
                this.end = nameEnd + 1;
                return characters;
            }
        }
        for (; nameEnd > start; nameEnd--) {
            String characters = NamedReferences.find(text.substring(start, nameEnd));
            if (characters == null) continue;
            this.end = nameEnd;
            return characters;
        }
        return null;
    }

    /**
     * The ones that the specification of WebVTT names, so nearly no file needs the large table.
     */
    @Nullable
    private static String findCommon(String name) {
        return switch (name) {
            case "amp;" -> "&";
            case "lt;" -> "<";
            case "gt;" -> ">";
            case "lrm;" -> "\u200E";
            case "rlm;" -> "\u200F";
            case "nbsp;" -> "\u00A0";
            default -> null;
        };
    }

    @Nullable
    private String readNumber(String text, int position) {
        boolean hexadecimal = (position < text.length()) && ((text.charAt(position) | 0x20) == 'x');
        if (hexadecimal) position++;
        int radix = hexadecimal ? 16 : 10;
        int start = position;
        int number = 0;
        for (; position < text.length(); position++) {
            char character = text.charAt(position);
            int digit = (character < 0x80) ? Character.digit(character, radix) : -1;
            if (digit < 0) break;
            // Everything above is wrong, so its exact value doesn't matter
            number = Math.min((number * radix) + digit, Character.MAX_CODE_POINT + 1);
        }
        if (position == start) return null;
        this.end = ((position < text.length()) && (text.charAt(position) == ';')) ? (position + 1) : position;
        if ((number == 0) || (number > Character.MAX_CODE_POINT) || ((number >= Character.MIN_SURROGATE) && (number <= Character.MAX_SURROGATE))) return REPLACEMENT;
        // These would be control characters, but HTML has the ones of Windows-1252 there
        if ((number >= 0x80) && (number <= 0x9F)) {
            String character = new String(new byte[] {(byte) number}, WINDOWS_1252);
            if (!character.equals(REPLACEMENT)) return character;
        }
        return Character.toString(number);
    }

}
