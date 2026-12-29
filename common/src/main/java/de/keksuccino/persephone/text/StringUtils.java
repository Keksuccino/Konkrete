package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Basic helpers for strings. All of them search for plain text, never for regular expressions, and return the text itself if there is nothing to change.<br>
 * Everything that ignores case works the same on every system, no matter which language it uses.
 * <p>
 * The other classes of this package cover the bigger topics, for example {@link TextLines}, {@link TextSplitter}, {@link TextShortener}, {@link TextCleaner},
 * {@link TextEscaper}, {@link TextCase} and {@link TextTemplate}.
 */
public final class StringUtils {

    private StringUtils() {
    }

    // ---------------------------------------- Missing Text ----------------------------------------

    /**
     * @return If the text is NULL, empty, or only consists of whitespace.
     */
    public static boolean isBlank(@Nullable String text) {
        return (text == null) || text.isBlank();
    }

    @NotNull
    public static String emptyIfNull(@Nullable String text) {
        return (text != null) ? text : "";
    }

    @Nullable
    public static String nullIfBlank(@Nullable String text) {
        return isBlank(text) ? null : text;
    }

    /**
     * @return The text without the whitespace around it, or NULL if nothing else is left.
     */
    @Nullable
    public static String stripToNull(@Nullable String text) {
        return isBlank(text) ? null : text.strip();
    }

    /**
     * @return The text, or the fallback if the text is NULL, empty, or only consists of whitespace.
     */
    @NotNull
    public static String defaultIfBlank(@Nullable String text, @NotNull String fallback) {
        return isBlank(text) ? fallback : text;
    }

    // ---------------------------------------- Parsing ----------------------------------------

    /**
     * Only accepts {@code true} and {@code false}, in any case and with whitespace around them. {@link Boolean#parseBoolean(String)} returns {@code false} for everything else instead.<br>
     * Use {@link de.keksuccino.persephone.math.MathUtils#parseInt(String, int)} and its other methods for numbers.
     *
     * @return The value, or the fallback if the text is NULL or something else.
     */
    public static boolean parseBoolean(@Nullable String text, boolean fallback) {
        if (text == null) return fallback;
        String value = text.strip();
        return value.equalsIgnoreCase("true") || (fallback && !value.equalsIgnoreCase("false"));
    }

    // ---------------------------------------- Ignoring Case ----------------------------------------

    public static boolean containsIgnoreCase(@NotNull String text, @NotNull String search) {
        return indexOfIgnoreCase(text, search, 0) >= 0;
    }

    public static boolean startsWithIgnoreCase(@NotNull String text, @NotNull String prefix) {
        return text.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    public static boolean endsWithIgnoreCase(@NotNull String text, @NotNull String suffix) {
        return text.regionMatches(true, text.length() - suffix.length(), suffix, 0, suffix.length());
    }

    /**
     * Works like {@link String#indexOf(String, int)}, but ignores case.
     */
    public static int indexOfIgnoreCase(@NotNull String text, @NotNull String search, int fromIndex) {
        int lastStart = text.length() - search.length();
        for (int i = Math.clamp(fromIndex, 0, text.length()); i <= lastStart; i++) {
            if (text.regionMatches(true, i, search, 0, search.length())) return i;
        }
        return -1;
    }

    // ---------------------------------------- Prefixes and Suffixes ----------------------------------------

    @NotNull
    public static String removePrefix(@NotNull String text, @NotNull String prefix) {
        return text.startsWith(prefix) ? text.substring(prefix.length()) : text;
    }

    @NotNull
    public static String removeSuffix(@NotNull String text, @NotNull String suffix) {
        return text.endsWith(suffix) ? text.substring(0, text.length() - suffix.length()) : text;
    }

    /**
     * Removes the prefix as often as the text starts with it, so without {@code /}, {@code ///path} becomes {@code path}.
     */
    @NotNull
    public static String removeRepeatedPrefix(@NotNull String text, @NotNull String prefix) {
        if (prefix.isEmpty()) return text;
        int start = 0;
        while (text.startsWith(prefix, start)) start += prefix.length();
        return text.substring(start);
    }

    /**
     * Removes the suffix as often as the text ends with it, so without {@code /}, {@code path///} becomes {@code path}.
     */
    @NotNull
    public static String removeRepeatedSuffix(@NotNull String text, @NotNull String suffix) {
        if (suffix.isEmpty()) return text;
        int end = text.length();
        while (text.startsWith(suffix, end - suffix.length())) end -= suffix.length();
        return text.substring(0, end);
    }

    /**
     * Adds the prefix if the text doesn't start with it yet.
     */
    @NotNull
    public static String ensurePrefix(@NotNull String text, @NotNull String prefix) {
        return text.startsWith(prefix) ? text : (prefix + text);
    }

    /**
     * Adds the suffix if the text doesn't end with it yet.
     */
    @NotNull
    public static String ensureSuffix(@NotNull String text, @NotNull String suffix) {
        return text.endsWith(suffix) ? text : (text + suffix);
    }

    // ---------------------------------------- Parts Around Markers ----------------------------------------

    /**
     * @return Everything before the first marker, or NULL if the text doesn't contain the marker.
     */
    @Nullable
    public static String before(@NotNull String text, @NotNull String marker) {
        int index = text.indexOf(marker);
        return (index >= 0) ? text.substring(0, index) : null;
    }

    /**
     * @return Everything before the last marker, or NULL if the text doesn't contain the marker.
     */
    @Nullable
    public static String beforeLast(@NotNull String text, @NotNull String marker) {
        int index = text.lastIndexOf(marker);
        return (index >= 0) ? text.substring(0, index) : null;
    }

    /**
     * @return Everything after the first marker, or NULL if the text doesn't contain the marker.
     */
    @Nullable
    public static String after(@NotNull String text, @NotNull String marker) {
        int index = text.indexOf(marker);
        return (index >= 0) ? text.substring(index + marker.length()) : null;
    }

    /**
     * @return Everything after the last marker, or NULL if the text doesn't contain the marker.
     */
    @Nullable
    public static String afterLast(@NotNull String text, @NotNull String marker) {
        int index = text.lastIndexOf(marker);
        return (index >= 0) ? text.substring(index + marker.length()) : null;
    }

    /**
     * Gets the text between two markers, so for {@code [group:} and {@code ]}, the result for {@code [group:abc][mode:and]} is {@code abc}.
     *
     * @return The text between the first start marker and the first end marker after it, or NULL if one of them is missing.
     */
    @Nullable
    public static String between(@NotNull String text, @NotNull String startMarker, @NotNull String endMarker) {
        int start = text.indexOf(startMarker);
        if (start < 0) return null;
        start += startMarker.length();
        int end = text.indexOf(endMarker, start);
        return (end >= 0) ? text.substring(start, end) : null;
    }

    /**
     * Works like {@link #between(String, String, String)}, but gets all parts between the markers.
     *
     * @return All parts in the order of the text as a new list, which is empty if there are none.
     * @throws IllegalArgumentException If a marker is empty.
     */
    @NotNull
    public static List<String> allBetween(@NotNull String text, @NotNull String startMarker, @NotNull String endMarker) {
        if (startMarker.isEmpty() || endMarker.isEmpty()) throw new IllegalArgumentException("The markers can't be empty");
        List<String> parts = new ArrayList<>();
        int start = text.indexOf(startMarker);
        while (start >= 0) {
            start += startMarker.length();
            int end = text.indexOf(endMarker, start);
            if (end < 0) break;
            parts.add(text.substring(start, end));
            start = text.indexOf(startMarker, end + endMarker.length());
        }
        return parts;
    }

    // ---------------------------------------- Searching and Replacing ----------------------------------------

    /**
     * @return How often the text contains the searched text. Matches never overlap, so {@code aaa} contains {@code aa} only once.
     */
    public static int countMatches(@NotNull String text, @NotNull String search) {
        if (search.isEmpty()) return 0;
        int count = 0;
        for (int i = text.indexOf(search); i >= 0; i = text.indexOf(search, i + search.length())) count++;
        return count;
    }

    @NotNull
    public static String replaceFirst(@NotNull String text, @NotNull String search, @NotNull String replacement) {
        return replaceAt(text, text.indexOf(search), search, replacement);
    }

    @NotNull
    public static String replaceLast(@NotNull String text, @NotNull String search, @NotNull String replacement) {
        return replaceAt(text, text.lastIndexOf(search), search, replacement);
    }

    @NotNull
    private static String replaceAt(@NotNull String text, int index, @NotNull String search, @NotNull String replacement) {
        return ((index < 0) || search.isEmpty()) ? text : (text.substring(0, index) + replacement + text.substring(index + search.length()));
    }

    /**
     * Works like {@link String#replace(CharSequence, CharSequence)}, but ignores case. Doesn't change anything if the searched text is empty.
     */
    @NotNull
    public static String replaceIgnoreCase(@NotNull String text, @NotNull String search, @NotNull String replacement) {
        int index = search.isEmpty() ? -1 : indexOfIgnoreCase(text, search, 0);
        if (index < 0) return text;
        StringBuilder result = new StringBuilder(text.length());
        int copiedUntil = 0;
        while (index >= 0) {
            result.append(text, copiedUntil, index).append(replacement);
            copiedUntil = index + search.length();
            index = indexOfIgnoreCase(text, search, copiedUntil);
        }
        return result.append(text, copiedUntil, text.length()).toString();
    }

    /**
     * Replaces every character with the replacement, except for the ones to keep. For example, keeping only spaces turns {@code my password} into {@code ** ********}.
     * Replaces simple emojis once and combined ones, like families, once for every part. Use a {@link CharacterFilter} directly for the same characters over and over.
     *
     * @param keepCharacters All characters that stay the way they are, for example {@code "0123456789."}.
     */
    @NotNull
    public static String replaceAllExcept(@NotNull String text, @NotNull String replacement, @NotNull String keepCharacters) {
        return CharacterFilter.allowing(keepCharacters).replaceForbidden(text, replacement);
    }

    /**
     * Also removes the whitespace between other characters. Use {@link String#strip()} to only remove it around the text.
     */
    @NotNull
    public static String removeWhitespace(@NotNull String text) {
        int length = text.length();
        for (int i = 0; i < length; i++) {
            if (!Character.isWhitespace(text.charAt(i))) continue;
            StringBuilder result = new StringBuilder(length).append(text, 0, i);
            for (int j = i + 1; j < length; j++) {
                char c = text.charAt(j);
                if (!Character.isWhitespace(c)) result.append(c);
            }
            return result.toString();
        }
        return text;
    }

}
