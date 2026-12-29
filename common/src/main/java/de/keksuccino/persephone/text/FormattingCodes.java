package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;

/**
 * Works with the formatting codes of Minecraft, like {@code §a} for green or {@code §l} for bold text. Codes are {@code 0-9}, {@code a-f}, {@code k-o} and {@code r}.<br>
 * Minecraft also accepts upper case codes after {@code §}. After all other prefixes, like the {@code &} that people can type more easily, only lower case codes count,
 * so names like {@code R&B} stay the way they are.
 * <p>
 * The codes that mods add with {@link CustomFormattingCodes} count too, but only after {@code §}.
 */
public final class FormattingCodes {

    /** The character Minecraft expects in front of formatting codes. */
    public static final char PREFIX = '§';

    private FormattingCodes() {
    }

    /**
     * @return If Minecraft reads the characters at the index and after it as formatting code.
     */
    public static boolean isCodeAt(@NotNull String text, int index) {
        return isCodeAt(text, index, PREFIX);
    }

    /**
     * Checks if there is a formatting code with the given prefix. After {@code §}, that can also be one in upper case or from {@link CustomFormattingCodes}. After all other prefixes, only the codes of
     * Minecraft in lower case count, so {@code &A} is no code.
     *
     * @param index Where the prefix should be.
     * @param prefix The character in front of codes, for example {@code &}.
     */
    public static boolean isCodeAt(@NotNull String text, int index, char prefix) {
        if ((index < 0) || ((index + 1) >= text.length()) || (text.charAt(index) != prefix)) return false;
        char code = text.charAt(index + 1);
        if (prefix != PREFIX) return isCode(code);
        if (!isCode(Character.toLowerCase(code)) && (CustomFormattingCodes.get(code) == null)) return false;
        // Minecraft always skips the character after a prefix, also if it is another prefix. So "§§a" is an unknown code and a normal "a".
        int firstPrefix = index;
        while ((firstPrefix > 0) && (text.charAt(firstPrefix - 1) == PREFIX)) firstPrefix--;
        return ((index - firstPrefix) % 2) == 0;
    }

    /**
     * Only knows the codes of Minecraft itself, in lower case.
     */
    static boolean isCode(int character) {
        return ((character >= '0') && (character <= '9')) || ((character >= 'a') && (character <= 'f')) || ((character >= 'k') && (character <= 'o')) || (character == 'r');
    }

    /**
     * If the text has at least one code that Minecraft would read, also one of {@link CustomFormattingCodes}. Only looks for {@code §}, so {@code &a} doesn't count.
     */
    public static boolean containsCodes(@NotNull String text) {
        return findCode(text, 0, PREFIX) >= 0;
    }

    /**
     * Removes all formatting codes that Minecraft would read, also the ones of {@link CustomFormattingCodes}. Only looks for {@code §}, so {@code &a} stays.
     */
    @NotNull
    public static String removeCodes(@NotNull String text) {
        return removeCodes(text, PREFIX);
    }

    /**
     * Removes all formatting codes with the given prefix. After {@code §}, that includes upper case codes and the ones of {@link CustomFormattingCodes}. After all other prefixes, only the codes of
     * Minecraft in lower case get removed, so {@code &A} stays.
     *
     * @param prefix The character in front of codes, for example {@code &}.
     * @return The text without any codes, also without the ones that only form when other codes are gone, like in {@code &&aa}.
     */
    @NotNull
    public static String removeCodes(@NotNull String text, char prefix) {
        int code = findCode(text, 0, prefix);
        if (code < 0) return text;
        StringBuilder result = new StringBuilder(text.length());
        if (prefix != PREFIX) {
            for (int i = 0; i < text.length(); i++) {
                char character = text.charAt(i);
                int last = result.length() - 1;
                if ((last >= 0) && (result.charAt(last) == prefix) && isCode(character)) {
                    result.setLength(last);
                } else {
                    result.append(character);
                }
            }
            return result.toString();
        }
        int copiedUntil = 0;
        while (code >= 0) {
            result.append(text, copiedUntil, code);
            copiedUntil = code + 2;
            code = findCode(text, copiedUntil, prefix);
        }
        return result.append(text, copiedUntil, text.length()).toString();
    }

    private static int findCode(@NotNull String text, int start, char prefix) {
        int index = text.indexOf(prefix, start);
        while ((index >= 0) && !isCodeAt(text, index, prefix)) index = text.indexOf(prefix, index + 1);
        return index;
    }

    /**
     * Converts {@code &a} to {@code §a}, for text that people write.
     */
    @NotNull
    public static String fromAmpersands(@NotNull String text) {
        return convertCodes(text, "&", "§");
    }

    /**
     * Converts {@code §a} to {@code &a}, for text that people should be able to edit. Custom codes keep their {@code §}, because {@link #fromAmpersands(String)} couldn't convert them back.
     */
    @NotNull
    public static String toAmpersands(@NotNull String text) {
        return convertCodes(text, "§", "&");
    }

    /**
     * Replaces the prefix of all formatting codes of Minecraft. The same prefix without a code after it stays, for example in {@code this & that}.
     *
     * @param oldPrefix The current prefix, which can have any length.
     * @param newPrefix The new prefix, which can have any length.
     */
    @NotNull
    public static String convertCodes(@NotNull String text, @NotNull String oldPrefix, @NotNull String newPrefix) {
        boolean minecraftPrefix = oldPrefix.equals("§");
        StringBuilder result = null;
        int copiedUntil = 0;
        int prefix = text.indexOf(oldPrefix);
        while (prefix >= 0) {
            int codeIndex = prefix + oldPrefix.length();
            if (codeIndex >= text.length()) break;
            char code = text.charAt(codeIndex);
            if (minecraftPrefix ? (isCode(Character.toLowerCase(code)) && isCodeAt(text, prefix)) : isCode(code)) {
                if (result == null) result = new StringBuilder(text.length() + 16);
                // Other prefixes only support lower case codes, so upper case ones have to change too
                result.append(text, copiedUntil, prefix).append(newPrefix).append(Character.toLowerCase(code));
                copiedUntil = codeIndex + 1;
                prefix = text.indexOf(oldPrefix, copiedUntil);
            } else {
                // The next prefix can overlap this one, like the second one in "&&a"
                prefix = text.indexOf(oldPrefix, prefix + 1);
            }
        }
        return (result != null) ? result.append(text, copiedUntil, text.length()).toString() : text;
    }

}
