package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.Comparator;

/**
 * Sorts text the way people expect it, with numbers in it compared by their value, so {@code file2} comes before {@code file10}. Numbers can have any length.<br>
 * Only text that is exactly the same counts as equal, so sorted sets and maps never lose entries.
 */
public enum NaturalOrder implements Comparator<String> {

    CASE_SENSITIVE,
    /** Case only decides between texts that are the same otherwise. */
    IGNORE_CASE;

    @Override
    public int compare(@NotNull String first, @NotNull String second) {
        int firstLength = first.length();
        int secondLength = second.length();
        int firstIndex = 0;
        int secondIndex = 0;
        while ((firstIndex < firstLength) && (secondIndex < secondLength)) {
            char firstCharacter = first.charAt(firstIndex);
            char secondCharacter = second.charAt(secondIndex);
            if (isDigit(firstCharacter) && isDigit(secondCharacter)) {
                int firstEnd = findDigitsEnd(first, firstIndex);
                int secondEnd = findDigitsEnd(second, secondIndex);
                int result = compareNumbers(first, firstIndex, firstEnd, second, secondIndex, secondEnd);
                if (result != 0) return result;
                firstIndex = firstEnd;
                secondIndex = secondEnd;
                continue;
            }
            if (firstCharacter != secondCharacter) {
                int result = Character.compare(this.fold(firstCharacter), this.fold(secondCharacter));
                if (result != 0) return result;
            }
            firstIndex++;
            secondIndex++;
        }
        int result = Integer.compare(firstLength - firstIndex, secondLength - secondIndex);
        // Only the case or leading zeros can still be different here
        return (result != 0) ? result : first.compareTo(second);
    }

    private char fold(char character) {
        // Some letters only become the same after converting them in both directions, see String.CASE_INSENSITIVE_ORDER
        return (this == IGNORE_CASE) ? Character.toLowerCase(Character.toUpperCase(character)) : character;
    }

    /**
     * Compares two numbers that only consist of digits. Works for numbers that are too big for all number types, without creating any objects.
     */
    static int compareNumbers(@NotNull String first, int firstStart, int firstEnd, @NotNull String second, int secondStart, int secondEnd) {
        while ((firstStart < firstEnd) && (first.charAt(firstStart) == '0')) firstStart++;
        while ((secondStart < secondEnd) && (second.charAt(secondStart) == '0')) secondStart++;
        int result = Integer.compare(firstEnd - firstStart, secondEnd - secondStart);
        while ((result == 0) && (firstStart < firstEnd)) {
            result = Character.compare(first.charAt(firstStart++), second.charAt(secondStart++));
        }
        return result;
    }

    private static int findDigitsEnd(@NotNull String text, int start) {
        int end = start;
        while ((end < text.length()) && isDigit(text.charAt(end))) end++;
        return end;
    }

    private static boolean isDigit(char character) {
        return (character >= '0') && (character <= '9');
    }

}
