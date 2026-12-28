package de.keksuccino.persephone.placeholder.placeholders.advanced;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces parts of a text, either plain text or with a regular expression.
 */
public final class ReplaceTextPlaceholder extends BuiltInPlaceholder {

    private static final String TEXT = "text";
    private static final String SEARCH = "search";
    private static final String REPLACEMENT = "replacement";
    private static final String USE_REGEX = "use_regex";
    private static final String REPLACE_ALL = "replace_all";
    private static final char ESCAPE = '\\';

    private final PatternCache patterns = new PatternCache();

    public ReplaceTextPlaceholder() {
        super("replace_text", PlaceholderCategory.ADVANCED, TEXT, "Hello World! This is a test.", SEARCH, "World", REPLACEMENT, "Minecraft", USE_REGEX, "false", REPLACE_ALL, "true");
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue(TEXT);
        String search = dps.getValue(SEARCH);
        if ((text == null) || (search == null)) return "";
        String replacement = dps.getString(REPLACEMENT, "");
        boolean replaceAll = dps.getBoolean(REPLACE_ALL, true);
        if (dps.getBoolean(USE_REGEX, false)) return this.replaceRegex(dps, text, search, replacement, replaceAll);
        String plainSearch = unescape(search);
        String plainReplacement = unescape(replacement);
        if (replaceAll) return text.replace(plainSearch, plainReplacement);
        int index = text.indexOf(plainSearch);
        return (index >= 0) ? (text.substring(0, index) + plainReplacement + text.substring(index + plainSearch.length())) : text;
    }

    @NotNull
    private String replaceRegex(@NotNull DeserializedPlaceholderString dps, @NotNull String text, @NotNull String regex, @NotNull String replacement, boolean replaceAll) {
        Pattern pattern = this.patterns.get(regex);
        if (pattern == null) {
            this.logProblem(dps, "The regular expression isn't valid", null);
            return text;
        }
        try {
            Matcher matcher = pattern.matcher(text);
            return replaceAll ? matcher.replaceAll(replacement) : matcher.replaceFirst(replacement);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            // For example, if the replacement uses a group that doesn't exist
            this.logProblem(dps, "The replacement isn't valid for this regular expression", ex);
            return text;
        }
    }

    /**
     * Quotes and braces can break the syntax of placeholders, so people can write a backslash in front of them. All other backslashes stay.
     */
    @NotNull
    private static String unescape(@NotNull String value) {
        int escape = value.indexOf(ESCAPE);
        if (escape < 0) return value;
        StringBuilder result = new StringBuilder(value.length());
        int start = 0;
        while ((escape >= 0) && (escape < (value.length() - 1))) {
            char next = value.charAt(escape + 1);
            if ((next == ESCAPE) || (next == '"') || (next == '{') || (next == '}')) {
                result.append(value, start, escape);
                start = escape + 1;
            }
            // Also skips the next character if it is another backslash, because that one belongs to this one
            escape = value.indexOf(ESCAPE, escape + 2);
        }
        return result.append(value, start, value.length()).toString();
    }

}
