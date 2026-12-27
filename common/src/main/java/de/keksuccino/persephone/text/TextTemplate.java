package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.Map;
import java.util.function.Function;

/**
 * Fills text with values, for messages, name patterns and generated files:
 *
 * <pre>{@code
 * TextTemplate.fill("Hello {player}, you have {count} messages", Map.of("player", "Tim", "count", 5));
 * }</pre>
 *
 * Goes through the text only once and never looks at the inserted values again, so they can contain anything, even other names in braces.
 * That's the difference to calling {@link String#replace(CharSequence, CharSequence)} multiple times. Unknown names stay in the text the way they are.
 */
public final class TextTemplate {

    private TextTemplate() {
    }

    /**
     * Replaces all {@code {name}} parts with the value of the name.
     */
    @NotNull
    public static String fill(@NotNull String text, @NotNull Map<String, ?> values) {
        return fill(text, "{", "}", values::get);
    }

    /**
     * Replaces all {@code {name}} parts with the value the function returns for the name.
     *
     * @param values Only gets called for names that are in the text, every time they are in there. Returns NULL for unknown names.
     */
    @NotNull
    public static String fill(@NotNull String text, @NotNull Function<? super String, ?> values) {
        return fill(text, "{", "}", values);
    }

    /**
     * Works like {@link #fill(String, Map)}, but with other markers around the names.
     */
    @NotNull
    public static String fill(@NotNull String text, @NotNull String startMarker, @NotNull String endMarker, @NotNull Map<String, ?> values) {
        return fill(text, startMarker, endMarker, values::get);
    }

    /**
     * Works like {@link #fill(String, Function)}, but with other markers around the names.
     *
     * @param startMarker For example <code>${</code>. Can be the same as the end marker, for names like {@code %name%}. But then the end of an unknown name can also be the
     *                    start of the next one, so different markers are the better choice for new formats.
     */
    @NotNull
    public static String fill(@NotNull String text, @NotNull String startMarker, @NotNull String endMarker, @NotNull Function<? super String, ?> values) {
        if (startMarker.isEmpty() || endMarker.isEmpty()) throw new IllegalArgumentException("The markers can't be empty");
        boolean sameMarkers = startMarker.equals(endMarker);
        StringBuilder result = null;
        int copiedUntil = 0;
        int start = text.indexOf(startMarker);
        while (start >= 0) {
            int nameStart = start + startMarker.length();
            int end = text.indexOf(endMarker, nameStart);
            if (end < 0) break;
            if (!sameMarkers) {
                // Uses the last start marker before the end, so a single brace somewhere in the text doesn't hide the names after it
                start = Math.max(start, text.lastIndexOf(startMarker, end - startMarker.length()));
                nameStart = start + startMarker.length();
            }
            Object value = values.apply(text.substring(nameStart, end));
            if (value != null) {
                if (result == null) result = new StringBuilder(text.length() + 16);
                result.append(text, copiedUntil, start).append(value);
                copiedUntil = end + endMarker.length();
                start = text.indexOf(startMarker, copiedUntil);
            } else {
                // The end of an unknown name can be the start of the next one if both markers are the same, like in "100% of %name%"
                start = text.indexOf(startMarker, sameMarkers ? end : (end + endMarker.length()));
            }
        }
        return (result != null) ? result.append(text, copiedUntil, text.length()).toString() : text;
    }

}
