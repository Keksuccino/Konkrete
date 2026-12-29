package de.keksuccino.persephone.text;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import de.keksuccino.persephone.rendering.font.TextSettings;
import net.minecraft.client.gui.Font;
import org.jetbrains.annotations.NotNull;
import java.util.function.ToDoubleFunction;

/**
 * Shortens text that is too long and shows that with a "…". Never cuts through emojis, letters with accents or formatting codes, so the result can be a bit shorter than allowed.<br>
 * Formatting codes in the part that gets cut out are gone, so the text after the "…" can have a different color than before.<br>
 * The methods with a font only work on the client, because servers have no fonts. Everything else works everywhere.
 */
// Servers use this class too, so only the methods with a font are allowed to use classes of the client. Using them when the class loads, like in a constant, would crash servers.
public final class TextShortener {

    public static final String ELLIPSIS = "…";

    private TextShortener() {
    }

    /**
     * Shortens the text at its end, like {@code Some long te…}.
     */
    @NotNull
    public static String shorten(@NotNull String text, int maxLength) {
        return shorten(text, maxLength, Position.END);
    }

    /**
     * Shortens the text to a maximum number of characters.
     *
     * @param maxLength How long the result can be, compared with {@link String#length()} and including the "…".
     * @param position Where to cut something out of the text.
     * @return The text itself if it is short enough. Empty if there isn't even enough space for the "…".
     */
    @NotNull
    public static String shorten(@NotNull String text, int maxLength, @NotNull Position position) {
        if (text.length() <= maxLength) return text;
        int keptLength = maxLength - ELLIPSIS.length();
        return (keptLength < 0) ? "" : cut(text, keptLength, position);
    }

    /**
     * Shortens the text at its end to fit into a width in the font of Minecraft.
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull Font font) {
        return shortenToWidth(text, maxWidth, font, Position.END);
    }

    /**
     * Shortens the text to fit into a width in the font of Minecraft. Works like {@link #shortenToWidth(String, double, ToDoubleFunction, Position)}.
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull Font font, @NotNull Position position) {
        // The font itself rounds widths up, so text that barely fits into a width like 10.5 would get shortened
        return shortenToWidth(text, maxWidth, font.getSplitter()::stringWidth, position);
    }

    /**
     * Shortens the text at its end to fit into a width in a smooth font. Only works in the main thread. If the text only gets drawn, {@link TextSettings} with a maximum width and one line do the same,
     * but faster.
     *
     * <p>If you keep the result, shorten the original text again when {@link SmoothFont#getRevision()} changes, because text can get another width while the game runs.</p>
     *
     * @param maxWidth How wide the result can be, in GUI units.
     * @param size The size the text gets drawn with, in GUI units like {@link TextSettings#DEFAULT_SIZE}, and not a scale.
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull SmoothFont font, float size) {
        return shortenToWidth(text, maxWidth, font, size, Position.END);
    }

    /**
     * Shortens the text to fit into a width in a smooth font. Only works in the main thread. If you keep the result, shorten the original text again when {@link SmoothFont#getRevision()} changes.
     *
     * @param maxWidth How wide the result can be, including the "…", in GUI units.
     * @param size The size the text gets drawn with, in GUI units like {@link TextSettings#DEFAULT_SIZE}, and not a scale.
     * @param position Where to cut something out of the text.
     * @return The text itself if it fits. Empty if there isn't even enough space for the "…".
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull SmoothFont font, float size, @NotNull Position position) {
        return shortenToWidth(text, maxWidth, part -> SmoothTextRenderer.getWidth(font, part, size), position);
    }

    /**
     * Shortens the text at its end to fit into a width.
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull ToDoubleFunction<String> measurer) {
        return shortenToWidth(text, maxWidth, measurer, Position.END);
    }

    /**
     * Shortens the text to fit into a width. Works with everything that can measure text.
     * Has to measure the text multiple times, so cut extremely long texts with {@link #truncate(String, int)} first.
     *
     * @param maxWidth How wide the result can be, including the "…", in the unit of the measurer.
     * @param measurer Returns the width of a text. If longer texts can be less wide, for example because of a code that ends bold text, the result can be a bit shorter than possible.
     * @param position Where to cut something out of the text.
     * @return The text itself if it fits. Empty if there isn't even enough space for the "…".
     */
    @NotNull
    public static String shortenToWidth(@NotNull String text, double maxWidth, @NotNull ToDoubleFunction<String> measurer, @NotNull Position position) {
        if (measurer.applyAsDouble(text) <= maxWidth) return text;
        String longestFitting = "";
        int low = 0;
        int high = text.length() - 1;
        while (low <= high) {
            int keptLength = (low + high) >>> 1;
            String shortened = cut(text, keptLength, position);
            if (measurer.applyAsDouble(shortened) <= maxWidth) {
                longestFitting = shortened;
                low = keptLength + 1;
            } else {
                high = keptLength - 1;
            }
        }
        return longestFitting;
    }

    /**
     * Only cuts off the end of the text, without adding a "…". Made for hard limits, like the maximum length of a value.
     */
    @NotNull
    public static String truncate(@NotNull String text, int maxLength) {
        return (text.length() <= maxLength) ? text : text.substring(0, Graphemes.floor(text, maxLength));
    }

    @NotNull
    private static String cut(@NotNull String text, int keptLength, @NotNull Position position) {
        int startLength = switch (position) {
            case START -> 0;
            case MIDDLE -> (keptLength + 1) / 2;
            case END -> keptLength;
        };
        int cutStart = Graphemes.floor(text, startLength);
        int cutEnd = Graphemes.ceil(text, text.length() - (keptLength - startLength));
        // Also cuts out the whitespace next to the "…". Every step needs a safe place to cut again, because an accent can also belong to a space.
        while ((cutStart > 0) && Character.isWhitespace(text.charAt(cutStart - 1))) cutStart = Graphemes.floor(text, cutStart - 1);
        while ((cutEnd < text.length()) && Character.isWhitespace(text.charAt(cutEnd))) cutEnd = Graphemes.ceil(text, cutEnd + 1);
        return text.substring(0, cutStart) + ELLIPSIS + text.substring(cutEnd);
    }

    public enum Position {

        /** Keeps the end, like {@code …/config/options.txt}. */
        START,
        /** Keeps the start and the end, like {@code some_long…name.png}. */
        MIDDLE,
        /** Keeps the start, like {@code Some long te…}. */
        END

    }

}
