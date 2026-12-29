package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.nbt.NbtNumbers;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Turns the data that a placeholder found into its text. The client and the server both use this, so the same data always looks the same. Dedicated servers load this class too, so it can't use anything of the client.
 */
final class NbtTexts {

    private NbtTexts() {
    }

    /**
     * @param returnType One of the options of {@link NbtParameters#RETURN_TYPE}. NULL and unknown ones count as {@code value}.
     * @param scale Numbers get multiplied with it, except for the return types {@code string} and {@code snbt}.
     */
    @NotNull
    static String toText(@NotNull Tag tag, @Nullable String returnType, double scale, @NotNull HolderLookup.Provider registries) {
        return switch ((returnType != null) ? returnType.toLowerCase(Locale.ROOT) : "") {
            case "string" -> tag.asString().orElse("");
            case "snbt" -> tag.toString();
            case "json" -> (tag instanceof CompoundTag) ? ComponentConverter.toJson(NbtUtils.toPrettyComponent(tag), registries) : toValue(tag, scale);
            default -> toValue(tag, scale);
        };
    }

    /**
     * Lists and compounds have no simple value, so they look like in commands.
     */
    @NotNull
    private static String toValue(@NotNull Tag tag, double scale) {
        if (tag instanceof NumericTag number) return NbtNumbers.format(number, scale);
        return (tag instanceof StringTag text) ? text.value() : tag.toString();
    }

}
