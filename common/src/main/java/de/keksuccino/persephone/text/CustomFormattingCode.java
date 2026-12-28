package de.keksuccino.persephone.text;

import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.function.UnaryOperator;

/**
 * A formatting code of a mod, see {@link CustomFormattingCodes}.
 *
 * @param character The character after the {@code §}, always in lower case.
 * @param style Gets the style in front of the code and returns the one for the text after it.
 */
public record CustomFormattingCode(@NotNull Identifier id, char character, @NotNull UnaryOperator<Style> style) {
}
