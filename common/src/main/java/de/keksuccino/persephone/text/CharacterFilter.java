package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.BitSet;

/**
 * Decides which characters are allowed in a text, for example in an input field. Filters never change, so they can get shared between threads.
 * All {@code with} and {@code without} methods return a new filter:
 *
 * <pre>{@code
 * CharacterFilter HEX_COLOR = CharacterFilter.HEX.with("#");
 * HEX_COLOR.filter("#ff 00 zz"); // "#ff00"
 * }</pre>
 *
 * Filters only look at single characters, so {@link #INTEGER} also accepts {@code 5-5}. Use {@link de.keksuccino.persephone.math.MathUtils} to check if text is a valid number.
 */
public final class CharacterFilter {

    public static final CharacterFilter DIGITS = allowing("").withRange('0', '9');
    public static final CharacterFilter INTEGER = DIGITS.with("+-");
    public static final CharacterFilter DECIMAL = INTEGER.with(".");
    public static final CharacterFilter HEX = DIGITS.withRange('a', 'f').withRange('A', 'F');
    /** For names of resources and files that have to work everywhere. Includes the dot for file extensions. */
    public static final CharacterFilter LOWERCASE_NAME = DIGITS.withRange('a', 'z').with("._-");
    public static final CharacterFilter NAME = LOWERCASE_NAME.withRange('A', 'Z');
    /** All characters that are allowed in URLs (RFC 3986). */
    public static final CharacterFilter URL = NAME.with("~:/?#[]@!$&'()*+,;=%");

    private final BitSet characters;
    /** If the characters are the only allowed ones, or the only forbidden ones. */
    private final boolean allowList;

    private CharacterFilter(@NotNull BitSet characters, boolean allowList) {
        // Copying a BitSet can also change the original one, but only if it uses more memory than it needs. Copies never do, so the filter is safe to use from multiple threads.
        this.characters = (BitSet) characters.clone();
        this.allowList = allowList;
    }

    /**
     * @return A filter that only allows the characters of the text.
     */
    @NotNull
    public static CharacterFilter allowing(@NotNull String characters) {
        return new CharacterFilter(new BitSet(), true).with(characters);
    }

    /**
     * @return A filter that allows everything except for the characters of the text.
     */
    @NotNull
    public static CharacterFilter forbidding(@NotNull String characters) {
        return new CharacterFilter(new BitSet(), false).without(characters);
    }

    /**
     * @return A filter that also allows the characters of the text.
     */
    @NotNull
    public CharacterFilter with(@NotNull String characters) {
        return this.change(characters, true);
    }

    /**
     * @return A filter that doesn't allow the characters of the text anymore.
     */
    @NotNull
    public CharacterFilter without(@NotNull String characters) {
        return this.change(characters, false);
    }

    /**
     * @param first The first character that should be allowed.
     * @param last The last character that should be allowed.
     */
    @NotNull
    public CharacterFilter withRange(int first, int last) {
        return this.changeRange(first, last, true);
    }

    /**
     * @param first The first character that should not be allowed anymore.
     * @param last The last character that should not be allowed anymore.
     */
    @NotNull
    public CharacterFilter withoutRange(int first, int last) {
        return this.changeRange(first, last, false);
    }

    @NotNull
    private CharacterFilter change(@NotNull String characters, boolean allowed) {
        BitSet changed = (BitSet) this.characters.clone();
        characters.codePoints().forEach(character -> changed.set(character, allowed == this.allowList));
        return new CharacterFilter(changed, this.allowList);
    }

    @NotNull
    private CharacterFilter changeRange(int first, int last, boolean allowed) {
        BitSet changed = (BitSet) this.characters.clone();
        changed.set(first, last + 1, allowed == this.allowList);
        return new CharacterFilter(changed, this.allowList);
    }

    /**
     * @param character A normal {@code char} or a code point, for characters that don't fit into one {@code char}, like emojis.
     */
    public boolean isAllowed(int character) {
        return this.characters.get(character) == this.allowList;
    }

    /**
     * @return If the text only contains allowed characters, which is also true for empty text.
     */
    public boolean isAllowed(@NotNull String text) {
        return this.findForbidden(text, 0) < 0;
    }

    /**
     * Removes all characters that are not allowed.
     *
     * @return The text itself if all characters are allowed.
     */
    @NotNull
    public String filter(@NotNull String text) {
        return this.replaceForbidden(text, "");
    }

    /**
     * Replaces every single character that is not allowed.
     *
     * @return The text itself if all characters are allowed.
     */
    @NotNull
    public String replaceForbidden(@NotNull String text, @NotNull String replacement) {
        int forbidden = this.findForbidden(text, 0);
        if (forbidden < 0) return text;
        StringBuilder result = new StringBuilder(text.length());
        int copiedUntil = 0;
        while (forbidden >= 0) {
            result.append(text, copiedUntil, forbidden).append(replacement);
            copiedUntil = forbidden + Character.charCount(text.codePointAt(forbidden));
            forbidden = this.findForbidden(text, copiedUntil);
        }
        return result.append(text, copiedUntil, text.length()).toString();
    }

    private int findForbidden(@NotNull String text, int start) {
        int index = start;
        while (index < text.length()) {
            int character = text.codePointAt(index);
            if (!this.isAllowed(character)) return index;
            index += Character.charCount(character);
        }
        return -1;
    }

}
