package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;

/**
 * Adds formatting codes that work everywhere where Minecraft reads its own ones, like in translations, item names and chat messages from the server:
 *
 * <pre>{@code
 * // "§zHello" is orange
 * CustomFormattingCodes.registerColor(Identifier.fromNamespaceAndPath("mymod", "orange"), 'z', 0xFF8800);
 * // "§yHello" slowly goes through all colors
 * CustomFormattingCodes.registerColor(Identifier.fromNamespaceAndPath("mymod", "rainbow"), 'y', () -> Mth.hsvToRgb((Util.getMillis() % 3000L) / 3000.0F, 0.8F, 1.0F));
 * }</pre>
 *
 * Register codes while the mod loads, because Minecraft remembers the styles of text that was already visible.
 * <p>
 * A character belongs to the first mod that registers it, until that mod gives it back with {@link #unregister(Identifier)}. All other mods get {@code false} and can try a different one.
 * Like the codes of Minecraft, custom ones ignore case. They only work after {@code §}, never after {@code &}, because every new code there could change normal text of other mods.
 */
public final class CustomFormattingCodes {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Gets read for every code in every text, also by multiple threads at once. So the array never changes, it only gets replaced as a whole. */
    private static volatile CustomFormattingCode[] codes = new CustomFormattingCode[0];

    private CustomFormattingCodes() {
    }

    /**
     * Registers a color. Like the colors of Minecraft, it turns off all other formatting in front of it, like bold text.
     *
     * @param rgb The color as {@code 0xRRGGBB}.
     * @return If the code works now, see {@link #register(Identifier, char, UnaryOperator)}.
     */
    public static boolean registerColor(@NotNull Identifier id, char character, int rgb) {
        return registerColor(id, character, TextColor.fromRgb(rgb));
    }

    /**
     * Registers a color that can change all the time. Turns off all other formatting in front of it, like bold text.
     *
     * @param rgb Returns the current color as {@code 0xRRGGBB}, see {@link DynamicTextColor#of(IntSupplier)}.
     * @return If the code works now, see {@link #register(Identifier, char, UnaryOperator)}.
     */
    public static boolean registerColor(@NotNull Identifier id, char character, @NotNull IntSupplier rgb) {
        return registerColor(id, character, DynamicTextColor.of(rgb));
    }

    private static boolean registerColor(@NotNull Identifier id, char character, @NotNull TextColor color) {
        // Applying any color of Minecraft first turns off the other formatting, but keeps things like fonts and click events
        return register(id, character, style -> style.applyLegacyFormat(ChatFormatting.WHITE).withColor(color));
    }

    /**
     * Registers a code that changes the style in any way. Registering the same ID again replaces its old code.
     *
     * @param character The character after the {@code §}. Can't be a code of Minecraft, whitespace, or half of an emoji.
     * @param style Gets the style in front of the code and returns the one for the text after it. Runs very often and in multiple threads, so it has to be fast and thread-safe.
     *              Has to return the same style every time. Only {@link DynamicTextColor} can change something later.
     * @return If the code works now. {@code false} if the character already belongs to a different ID. In that case, an old code of this ID stays the way it is.
     */
    public static synchronized boolean register(@NotNull Identifier id, char character, @NotNull UnaryOperator<Style> style) {
        Objects.requireNonNull(style);
        char code = Character.toLowerCase(character);
        if (FormattingCodes.isCode(code) || (code == FormattingCodes.PREFIX) || Character.isWhitespace(code) || Character.isSurrogate(code)) {
            throw new IllegalArgumentException("This character can't be a custom formatting code: '" + character + "'");
        }
        List<CustomFormattingCode> newCodes = new ArrayList<>(codes.length + 1);
        for (CustomFormattingCode existing : codes) {
            if (existing.id().equals(id)) continue;
            if (existing.character() == code) {
                LOGGER.warn("[PERSEPHONE] Can't register '{}' as formatting code of '{}', because it already belongs to '{}'", code, id, existing.id());
                return false;
            }
            newCodes.add(existing);
        }
        newCodes.add(new CustomFormattingCode(id, code, style));
        codes = newCodes.toArray(CustomFormattingCode[]::new);
        return true;
    }

    /**
     * Does nothing if there is no code with this ID.
     */
    public static synchronized void unregister(@NotNull Identifier id) {
        List<CustomFormattingCode> newCodes = new ArrayList<>(List.of(codes));
        if (newCodes.removeIf(code -> code.id().equals(id))) codes = newCodes.toArray(CustomFormattingCode[]::new);
    }

    /**
     * For code that reads formatting codes on its own.
     *
     * @param character The character after the {@code §}, in any case.
     * @return NULL if nobody registered the character. Also for all codes of Minecraft.
     */
    @Nullable
    public static CustomFormattingCode get(char character) {
        CustomFormattingCode[] currentCodes = codes;
        if (currentCodes.length == 0) return null;
        char lowerCase = Character.toLowerCase(character);
        for (CustomFormattingCode code : currentCodes) {
            if (code.character() == lowerCase) return code;
        }
        return null;
    }

    /**
     * @param character The character after the {@code §}, in any case.
     * @return The style for the text after the code. That's the given one if nobody registered the character.
     */
    @NotNull
    public static Style apply(char character, @NotNull Style style) {
        CustomFormattingCode code = get(character);
        return (code != null) ? code.style().apply(style) : style;
    }

}
