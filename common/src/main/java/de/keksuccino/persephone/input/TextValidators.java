package de.keksuccino.persephone.input;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.text.CharacterFilter;
import de.keksuccino.persephone.text.StringUtils;
import de.keksuccino.persephone.web.WebUrls;
import org.jetbrains.annotations.NotNull;
import java.util.function.Predicate;

/**
 * Checks if finished text in an input field is valid, for example before a dialog can get closed. None of them accepts NULL.
 *
 * <pre>{@code
 * Predicate<String> port = TextValidators.optional(TextValidators.intInRange(1, 65535));
 * confirmButton.active = port.test(editBox.getValue());
 * }</pre>
 *
 * <p>Use a {@link CharacterFilter} to limit what the user can type. These validators are not made for that, because text is often invalid while it's not complete yet, like {@code -} for a number.</p>
 */
public final class TextValidators {

    /** Accepts everything that has at least one character, even if it's only a space. Use {@link #NOT_BLANK} to reject text that only has spaces. */
    public static final Predicate<String> NOT_EMPTY = text -> (text != null) && !text.isEmpty();
    /** Accepts text that has at least one character besides spaces, tabs and line breaks. */
    public static final Predicate<String> NOT_BLANK = text -> !StringUtils.isBlank(text);
    /** Whole numbers from {@link Integer#MIN_VALUE} to {@link Integer#MAX_VALUE}, without spaces and without a decimal point. */
    public static final Predicate<String> INTEGER = MathUtils::isInteger;
    /** Whole numbers, numbers with a decimal point like {@code -12.5}, and ones like {@code 1e3}. Without spaces, and not {@code NaN}, {@code Infinity} or numbers that are too big for a double. */
    public static final Predicate<String> DECIMAL = MathUtils::isFiniteNumber;
    /** Everything that {@link DrawableColor#parse(String)} understands, like {@code #FF8800}. */
    public static final Predicate<String> COLOR = text -> (text != null) && (DrawableColor.parse(text) != null);
    /** Full HTTP and HTTPS links. */
    public static final Predicate<String> WEB_URL = WebUrls::isWebUrl;

    private TextValidators() {
    }

    /**
     * Accepts whole numbers from {@code min} to {@code max}, including both.
     */
    @NotNull
    public static Predicate<String> intInRange(int min, int max) {
        return text -> {
            Integer number = MathUtils.tryParseInt(text);
            return (number != null) && MathUtils.isInRange((long)number, min, max);
        };
    }

    /**
     * Accepts text that only has allowed characters, so also empty text.
     */
    @NotNull
    public static Predicate<String> characters(@NotNull CharacterFilter filter) {
        return text -> (text != null) && filter.isAllowed(text);
    }

    /**
     * Also accepts empty text, everything else has to pass the given check.
     */
    @NotNull
    public static Predicate<String> optional(@NotNull Predicate<String> validator) {
        return text -> (text != null) && (text.isEmpty() || validator.test(text));
    }

}
