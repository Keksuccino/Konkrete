package de.keksuccino.persephone.rendering.pixel;

import de.keksuccino.persephone.rendering.DrawableColor;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Gives the characters of a {@link PixelSprite} their colors. Characters without a color are transparent, which is usually the {@code '.'}.
 *
 * <pre>{@code
 * static final PixelPalette RED = PixelPalette.builder()
 *         .rgb('1', 0xE03A3A)
 *         .rgb('2', 0xA01E2C, 130) // Transparent, with an alpha of 130 of 255
 *         .build();
 * }</pre>
 *
 * <p>Palettes never change, and palettes with the same colors are equal. Every new palette creates a new version of the sprites it gets used with, so only create one when its colors change
 * and never in every frame.</p>
 */
public final class PixelPalette {

    /** Sprites and palettes only support ASCII characters. */
    static final int CODE_COUNT = 128;
    public static final PixelPalette EMPTY = new PixelPalette(new int[CODE_COUNT]);

    private final int[] colors;
    private final int hash;

    private PixelPalette(int @NotNull [] colors) {
        this.colors = colors;
        this.hash = Arrays.hashCode(colors);
    }

    @NotNull
    public static Builder builder() {
        return new Builder(null);
    }

    /**
     * Returns the ARGB color of a character, or 0 if it has none.
     */
    public int getColor(char code) {
        return (code < CODE_COUNT) ? this.colors[code] : 0;
    }

    /**
     * Returns a copy of this palette with a different color for one character.
     *
     * @param code only ASCII characters
     */
    @NotNull
    public PixelPalette withColor(char code, int argb) {
        return new Builder(this).argb(code, argb).build();
    }

    /**
     * Returns a builder that starts with all colors of this palette.
     */
    @NotNull
    public Builder toBuilder() {
        return new Builder(this);
    }

    int colorAt(int code) {
        return this.colors[code];
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) return true;
        if (!(o instanceof PixelPalette other)) return false;
        return (this.hash == other.hash) && Arrays.equals(this.colors, other.colors);
    }

    @Override
    public int hashCode() {
        return this.hash;
    }

    public static final class Builder {

        private final int[] colors = new int[CODE_COUNT];

        private Builder(@Nullable PixelPalette base) {
            if (base != null) System.arraycopy(base.colors, 0, this.colors, 0, CODE_COUNT);
        }

        /**
         * Sets a color without transparency. The highest 8 bits get ignored.
         *
         * @param code only ASCII characters
         */
        @NotNull
        public Builder rgb(char code, int rgb) {
            return this.argb(code, ARGB.opaque(rgb));
        }

        /**
         * Sets a color with an alpha from 0 to 255. The highest 8 bits of the color get ignored.
         *
         * @param code only ASCII characters
         */
        @NotNull
        public Builder rgb(char code, int rgb, int alpha) {
            return this.argb(code, DrawableColor.withAlpha(rgb, alpha));
        }

        /**
         * Sets a color. Its highest 8 bits are the alpha, so {@code 0xE03A3A} would be invisible. Use {@link #rgb(char, int)} for colors without alpha.
         *
         * @param code only ASCII characters
         * @throws IllegalArgumentException If it's another character.
         */
        @NotNull
        public Builder argb(char code, int argb) {
            if (code >= CODE_COUNT) throw new IllegalArgumentException("Only ASCII characters can have a color: " + code);
            this.colors[code] = argb;
            return this;
        }

        @NotNull
        public PixelPalette build() {
            return new PixelPalette(this.colors.clone());
        }

    }

}
