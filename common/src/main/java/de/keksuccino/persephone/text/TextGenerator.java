package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * Creates unique names and random text.
 */
public final class TextGenerator {

    private static final String LETTERS_AND_DIGITS = "abcdefghijklmnopqrstuvwxyz0123456789";
    /** Longer numbers at the end of names usually have a meaning, like years, so they don't get increased. */
    private static final int MAX_COUNTER_DIGITS = 3;

    private TextGenerator() {
    }

    // ---------------------------------------- Unique Names ----------------------------------------

    /**
     * Works like {@link #createUniqueName(String, String, Predicate)}, with a space in front of the number, like {@code My Layout 2}.
     */
    @NotNull
    public static String createUniqueName(@NotNull String name, @NotNull Predicate<String> isTaken) {
        return createUniqueName(name, " ", isTaken);
    }

    /**
     * Adds a number to the name if it is already taken, starting with 2. If the name already has a number, it gets increased, so {@code Layout 2} becomes {@code Layout 3}
     * instead of {@code Layout 2 2}, and {@code shot_007} becomes {@code shot_008} with {@code _} as separator. Numbers with more than 3 digits don't count, because they are usually something like a year.
     *
     * @param separator Gets added between the name and the number, for example {@code _} for IDs.
     * @param isTaken Returns if a name is already in use, for example {@code layouts::containsKey}.
     * @return The name itself if it is still free.
     */
    @NotNull
    public static String createUniqueName(@NotNull String name, @NotNull String separator, @NotNull Predicate<String> isTaken) {
        if (!isTaken.test(name)) return name;
        String baseName = name;
        int counter = 2;
        int digitsStart = name.length();
        while ((digitsStart > 0) && CharacterFilter.DIGITS.isAllowed(name.charAt(digitsStart - 1))) digitsStart--;
        int digits = name.length() - digitsStart;
        // Without anything in front of the separator, the number is the name itself
        if ((digits > 0) && (digits <= MAX_COUNTER_DIGITS) && (digitsStart > separator.length()) && name.startsWith(separator, digitsStart - separator.length())) {
            baseName = name.substring(0, digitsStart - separator.length());
            counter = Integer.parseInt(name.substring(digitsStart)) + 1;
        } else {
            digits = 0;
        }
        String uniqueName;
        do {
            String number = Integer.toString(counter++);
            uniqueName = baseName + separator + "0".repeat(Math.max(0, digits - number.length())) + number;
        } while (isTaken.test(uniqueName));
        return uniqueName;
    }

    // ---------------------------------------- Random Text ----------------------------------------

    /**
     * Creates a random ID out of lower case letters and digits, so it also works in names of files and resources. With 12 characters or more, it's practically impossible to get the same one twice.
     * Not made for security-related things like tokens. Use {@link #randomText(RandomGenerator, int, String)} with a {@link java.security.SecureRandom} for them.
     */
    @NotNull
    public static String randomId(int length) {
        return randomText(length, LETTERS_AND_DIGITS);
    }

    /**
     * Works like {@link #randomText(RandomGenerator, int, String)}, but not made for security-related things like tokens.
     */
    @NotNull
    public static String randomText(int length, @NotNull String characters) {
        return randomText(ThreadLocalRandom.current(), length, characters);
    }

    /**
     * @param length The number of characters. Characters like emojis count once, even though they consist of two {@code char}s.
     * @param characters The characters to pick from. Characters that are in there multiple times are more likely.
     * @throws IllegalArgumentException If the length is negative or there are no characters.
     */
    @NotNull
    public static String randomText(@NotNull RandomGenerator random, int length, @NotNull String characters) {
        if ((length < 0) || characters.isEmpty()) throw new IllegalArgumentException("Can't create random text with a length of " + length + " out of the characters '" + characters + "'");
        int[] codePoints = characters.codePoints().toArray();
        StringBuilder result = new StringBuilder(length);
        for (int i = 0; i < length; i++) result.appendCodePoint(codePoints[random.nextInt(codePoints.length)]);
        return result.toString();
    }

}
