package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import java.util.function.BiConsumer;

/**
 * Reads the settings of cues and regions, like {@code align:start size:50%} (sections 6.2 and 6.3 of the specification). Names and values are exact, also in upper and lower case. Whatever is wrong gets left out.
 */
final class SettingReader {

    private SettingReader() {
    }

    /**
     * Goes through all settings in the order of the text.
     *
     * @param target Gets the name and the value, both with at least one character.
     */
    static void read(@NotNull String text, @NotNull BiConsumer<String, String> target) {
        int position = 0;
        while (position < text.length()) {
            if (TimestampReader.isSpace(text.charAt(position))) {
                position++;
                continue;
            }
            int end = position;
            while ((end < text.length()) && !TimestampReader.isSpace(text.charAt(end))) end++;
            int colon = text.indexOf(':', position);
            if ((colon > position) && (colon < (end - 1))) target.accept(text.substring(position, colon), text.substring(colon + 1, end));
            position = end;
        }
    }

    /**
     * Reads a number with a percent sign, like {@code 12.5%}.
     *
     * @return From 0 to 100, or NaN if it's something else.
     */
    static double readPercentage(@NotNull String text) {
        if (!text.endsWith("%")) return Double.NaN;
        double number = readNumber(text.substring(0, text.length() - 1));
        return (number <= 100.0) ? number : Double.NaN;
    }

    /**
     * Reads a number without a sign. If it has a point, there have to be digits at both sides of it.
     *
     * @return NaN if it's something else.
     */
    static double readNumber(@NotNull String text) {
        int point = text.indexOf('.');
        String whole = (point < 0) ? text : text.substring(0, point);
        if (!isNumber(whole) || ((point >= 0) && !isNumber(text.substring(point + 1)))) return Double.NaN;
        return Double.parseDouble(text);
    }

    /**
     * If a text has at least one digit and nothing else.
     */
    static boolean isNumber(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if ((text.charAt(i) < '0') || (text.charAt(i) > '9')) return false;
        }
        return !text.isEmpty();
    }

}
