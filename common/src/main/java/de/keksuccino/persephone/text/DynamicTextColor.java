package de.keksuccino.persephone.text;

import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.function.IntSupplier;

/**
 * Creates text colors that can change all the time, also after the text got created, for example for rainbow text or for colors of a theme:
 *
 * <pre>{@code
 * Component title = Component.literal("Hello").withColor(DynamicTextColor.of(() -> theme.getTitleColor()));
 * }</pre>
 *
 * Use one color for multiple texts if possible, because two of them never count as equal, even if they currently look the same.
 * When Minecraft saves such a text or sends it to other players, it keeps the color of that moment.
 */
public final class DynamicTextColor {

    private DynamicTextColor() {
    }

    /**
     * @param rgb Returns the current color as {@code 0xRRGGBB}. Runs for every visible character in every frame, so it has to be fast. Can also run in other threads than the main one.
     */
    @NotNull
    public static TextColor of(@NotNull IntSupplier rgb) {
        Objects.requireNonNull(rgb);
        TextColor color = TextColor.fromRgb(0xFFFFFF);
        // The mixin is only missing in unit tests. The color always is white there.
        if ((Object)color instanceof DynamicTextColorHolder holder) holder.setDynamicColor_Persephone(rgb);
        return color;
    }

}
