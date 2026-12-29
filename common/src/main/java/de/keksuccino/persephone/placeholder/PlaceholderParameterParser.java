package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.parameter.ParameterList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the parameters of one placeholder in place, from its raw text.
 *
 * <p>Values can contain nested placeholders and quotes without escaping, so the end of a value can't be found by its quotes alone.
 * A value starts after <code>"name":"</code> of one of the parameters of the placeholder. It ends at the first unescaped quote
 * that is followed by <code>,"name":"</code> of another parameter, or by the two closing braces at the end of the placeholder.
 * Structural whitespace (see {@link PlaceholderScanner#skipStructuralWhitespace(String, int)}) can stand between these tokens.
 * A value is kept exactly as it is, including all of its whitespace.</p>
 *
 * <p>What stands in front of the parameters, which is <code>"params":{</code>, never gets checked. Texts from older versions have <code>"values":{</code> there, and always have to keep working.</p>
 *
 * <p>Brace blocks inside a value, like nested placeholders, can't end the value, so quotes inside them get ignored.
 * A block uses the same end rules as placeholders (see {@link PlaceholderScanner}). A <code>{</code> without an end is a normal
 * character of the value.</p>
 */
final class PlaceholderParameterParser {

    private static final char OPEN_BRACE = '{';
    private static final char CLOSE_BRACE = '}';
    private static final char QUOTE = '"';
    private static final char COLON = ':';
    private static final char COMMA = ',';

    private final String placeholder;
    private final int length;
    private final ParameterList parameters;
    private final List<String> acceptedNames;
    @Nullable
    private PlaceholderScanner blockScanner;
    @Nullable
    private String matchedName;

    private PlaceholderParameterParser(@NotNull String placeholder, @NotNull ParameterList parameters) {
        this.placeholder = placeholder;
        this.length = placeholder.length();
        this.parameters = parameters;
        this.acceptedNames = parameters.getAcceptedNames();
    }

    /**
     * @param placeholder The raw text of one placeholder, from its opening to its closing brace.
     * @param identifierStart The index of the first character of the identifier.
     * @param parameters The parameters the placeholder supports. Others get ignored.
     * @return The values by the names of their parameters, which never are legacy names.
     */
    @NotNull
    static Map<String, String> parse(@NotNull String placeholder, int identifierStart, @NotNull ParameterList parameters) {
        if (parameters.isEmpty()) return new HashMap<>(0);
        // The values of the parameters get replaced in the order of this map, and placeholders with side effects can depend on it, so it has to stay a normal hash map
        Map<String, String> params = new HashMap<>();
        findPositions(placeholder, identifierStart, parameters).forEach((name, position) -> params.put(name, position.cut(placeholder)));
        return params;
    }

    /**
     * Like {@link #parse(String, int, ParameterList)}, but only finds out where the values are. If a parameter stands there twice, the last one counts, but legacy names never win over the real one.
     */
    @NotNull
    static Map<String, Position> findPositions(@NotNull String placeholder, int identifierStart, @NotNull ParameterList parameters) {
        Map<String, Position> positions = new HashMap<>();
        int identifierEnd = parameters.isEmpty() ? -1 : placeholder.indexOf(QUOTE, identifierStart);
        if (identifierEnd < 0) return positions;
        // The parameters come after the comma behind the identifier
        int commaIndex = placeholder.indexOf(COMMA, identifierEnd + 1);
        if (commaIndex >= 0) new PlaceholderParameterParser(placeholder, parameters).readParameters(commaIndex + 1, positions);
        return positions;
    }

    private void readParameters(int from, @NotNull Map<String, Position> positions) {
        int index = from;
        while (index < this.length) {
            int quoteIndex = this.placeholder.indexOf(QUOTE, index);
            if (quoteIndex < 0) return;
            int valueStart = this.matchValueStart(quoteIndex);
            if (valueStart < 0) {
                index = quoteIndex + 1;
                continue;
            }
            String name = this.matchedName;
            int valueEnd = this.findValueEnd(valueStart);
            // A value without an end takes the rest of the placeholder, so nothing after it can be a parameter
            if (valueEnd < 0) return;
            String realName = this.parameters.get(name).getName();
            boolean legacyName = !realName.equals(name);
            Position existing = positions.get(realName);
            if (!legacyName || (existing == null) || existing.legacyName()) positions.put(realName, new Position(valueStart, valueEnd, legacyName));
            index = valueEnd + 1;
        }
    }

    /**
     * Checks if <code>"name":"</code> of a parameter starts at the quote, and remembers the name in {@link #matchedName}.
     *
     * @return The index of the first character of the value, or -1 if no parameter starts at the quote.
     */
    private int matchValueStart(int quoteIndex) {
        int nameStart = quoteIndex + 1;
        for (String name : this.acceptedNames) {
            int nameEnd = nameStart + name.length();
            if ((nameEnd < this.length) && (this.placeholder.charAt(nameEnd) == QUOTE) && this.placeholder.startsWith(name, nameStart)) {
                int index = PlaceholderScanner.skipStructuralWhitespace(this.placeholder, nameEnd + 1);
                if ((index >= this.length) || (this.placeholder.charAt(index) != COLON)) continue;
                index = PlaceholderScanner.skipStructuralWhitespace(this.placeholder, index + 1);
                if ((index >= this.length) || (this.placeholder.charAt(index) != QUOTE)) continue;
                this.matchedName = name;
                return index + 1;
            }
        }
        return -1;
    }

    /**
     * @return The index of the quote that ends the value, or -1 if the value has no end.
     */
    private int findValueEnd(int valueStart) {
        for (int i = valueStart; i < this.length; i++) {
            char c = this.placeholder.charAt(i);
            if (c == QUOTE) {
                if (!PlaceholderScanner.isEscaped(this.placeholder, i) && this.isValueEnd(i)) return i;
            } else if (c == OPEN_BRACE) {
                if (!PlaceholderScanner.isEscaped(this.placeholder, i)) {
                    int blockEnd = this.getBlockScanner().findEnd(i);
                    if (blockEnd >= 0) i = blockEnd;
                }
            }
        }
        return -1;
    }

    private boolean isValueEnd(int quoteIndex) {
        int index = PlaceholderScanner.skipStructuralWhitespace(this.placeholder, quoteIndex + 1);
        if (index >= this.length) return false;
        char c = this.placeholder.charAt(index);
        if (c == COMMA) {
            index = PlaceholderScanner.skipStructuralWhitespace(this.placeholder, index + 1);
            return (index < this.length) && (this.placeholder.charAt(index) == QUOTE) && (this.matchValueStart(index) >= 0);
        }
        if (c == CLOSE_BRACE) {
            // The closing braces of the parameters and of the placeholder
            index = PlaceholderScanner.skipStructuralWhitespace(this.placeholder, index + 1);
            if ((index >= this.length) || (this.placeholder.charAt(index) != CLOSE_BRACE)) return false;
            return PlaceholderScanner.skipStructuralWhitespace(this.placeholder, index + 1) >= this.length;
        }
        return false;
    }

    @NotNull
    private PlaceholderScanner getBlockScanner() {
        if (this.blockScanner == null) this.blockScanner = new PlaceholderScanner(this.placeholder);
        return this.blockScanner;
    }

    /**
     * Where the value of a parameter stands in the placeholder.
     *
     * @param start The index of the first character of the value.
     * @param end The index after the last character of the value.
     * @param legacyName If the parameter has one of its legacy names there.
     */
    record Position(int start, int end, boolean legacyName) {

        @NotNull
        String cut(@NotNull String placeholder) {
            return placeholder.substring(this.start, this.end);
        }

    }

}
