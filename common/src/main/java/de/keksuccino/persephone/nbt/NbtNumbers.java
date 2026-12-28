package de.keksuccino.persephone.nbt;

import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;

/**
 * Formats numbers of NBT data like Minecraft writes them in commands, with a letter for the type at the end: {@code 5b}, {@code 5s}, {@code 5}, {@code 5L}, {@code 5.0f} or {@code 5.0d}.
 */
public final class NbtNumbers {

    private NbtNumbers() {
    }

    /**
     * Multiplies the number with the scale. Whole numbers stay whole numbers and get rounded. The type stays the same if the result fits into it, otherwise it becomes the smallest one that is
     * big enough.
     *
     * @param scale 1 returns the exact number. NaN and infinite scales count as 1.
     */
    @NotNull
    public static String format(@NotNull NumericTag number, double scale) {
        // Calculating with 1 would be wrong for very big longs, because a double can't store them exactly
        if (!Double.isFinite(scale) || (scale == 1.0D)) return number.toString();
        double scaled = Math.clamp(number.doubleValue() * scale, -Double.MAX_VALUE, Double.MAX_VALUE);
        if (number instanceof FloatTag && Float.isFinite((float) scaled)) return (float) scaled + "f";
        if (number instanceof FloatTag || number instanceof DoubleTag) return scaled + "d";
        return formatWhole(number, Math.round(scaled));
    }

    @NotNull
    private static String formatWhole(@NotNull NumericTag source, long value) {
        // The IDs of the types go up with their size: byte, short, int, long
        int type = Math.max(source.getId(), getSmallestType(value));
        return switch (type) {
            case Tag.TAG_BYTE -> value + "b";
            case Tag.TAG_SHORT -> value + "s";
            case Tag.TAG_INT -> Long.toString(value);
            default -> value + "L";
        };
    }

    private static int getSmallestType(long value) {
        if (value == (byte) value) return Tag.TAG_BYTE;
        if (value == (short) value) return Tag.TAG_SHORT;
        return (value == (int) value) ? Tag.TAG_INT : Tag.TAG_LONG;
    }

}
