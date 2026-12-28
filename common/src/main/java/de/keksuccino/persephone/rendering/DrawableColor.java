package de.keksuccino.persephone.rendering;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Color;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * An immutable color with an alpha channel.
 *
 * <pre>{@code
 * DrawableColor color = DrawableColor.parse("#FF8800");
 * if (color != null) graphics.fill(x, y, x + width, y + height, color.withOpacity(0.5F).argb());
 * }</pre>
 *
 * <p>The static methods that take an ARGB integer do the same as the methods of the object, but without creating one, for code that runs very often.</p>
 *
 * @param argb the color in the format Minecraft draws with. Its highest 8 bits are the alpha channel, so {@code 0xFFFFFF} is an invisible white. Use {@link #ofRgb(int)} for integers without alpha.
 */
public record DrawableColor(int argb) {

    public static final DrawableColor TRANSPARENT = new DrawableColor(0x00000000);
    public static final DrawableColor WHITE = new DrawableColor(0xFFFFFFFF);
    public static final DrawableColor LIGHT_GRAY = new DrawableColor(0xFFC0C0C0);
    public static final DrawableColor GRAY = new DrawableColor(0xFF808080);
    public static final DrawableColor DARK_GRAY = new DrawableColor(0xFF404040);
    public static final DrawableColor BLACK = new DrawableColor(0xFF000000);
    public static final DrawableColor RED = new DrawableColor(0xFFFF0000);
    public static final DrawableColor ORANGE = new DrawableColor(0xFFFFA500);
    public static final DrawableColor YELLOW = new DrawableColor(0xFFFFFF00);
    public static final DrawableColor GREEN = new DrawableColor(0xFF00FF00);
    public static final DrawableColor CYAN = new DrawableColor(0xFF00FFFF);
    public static final DrawableColor BLUE = new DrawableColor(0xFF0000FF);
    public static final DrawableColor MAGENTA = new DrawableColor(0xFFFF00FF);

    /** The basic color names of HTML, which differ from the constants in some cases, for example "green" is a dark green there. */
    private static final Map<String, DrawableColor> HTML_COLORS = Map.ofEntries(
            Map.entry("transparent", TRANSPARENT),
            Map.entry("white", WHITE),
            Map.entry("silver", LIGHT_GRAY),
            Map.entry("gray", GRAY),
            Map.entry("grey", GRAY),
            Map.entry("black", BLACK),
            Map.entry("red", RED),
            Map.entry("maroon", ofRgb(0x800000)),
            Map.entry("orange", ORANGE),
            Map.entry("yellow", YELLOW),
            Map.entry("olive", ofRgb(0x808000)),
            Map.entry("lime", GREEN),
            Map.entry("green", ofRgb(0x008000)),
            Map.entry("aqua", CYAN),
            Map.entry("cyan", CYAN),
            Map.entry("teal", ofRgb(0x008080)),
            Map.entry("blue", BLUE),
            Map.entry("navy", ofRgb(0x000080)),
            Map.entry("fuchsia", MAGENTA),
            Map.entry("magenta", MAGENTA),
            Map.entry("purple", ofRgb(0x800080))
    );

    @NotNull
    public static DrawableColor of(int argb) {
        return new DrawableColor(argb);
    }

    /**
     * Ignores the highest 8 bits and makes the color opaque.
     */
    @NotNull
    public static DrawableColor ofRgb(int rgb) {
        return new DrawableColor(ARGB.opaque(rgb));
    }

    /**
     * Channels go from 0 to 255. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor of(int red, int green, int blue) {
        return of(red, green, blue, 255);
    }

    /**
     * Channels go from 0 to 255. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor of(int red, int green, int blue, int alpha) {
        return new DrawableColor(ARGB.color(clampChannel(alpha), clampChannel(red), clampChannel(green), clampChannel(blue)));
    }

    /**
     * Channels go from 0 to 1. Values outside of that get moved into the range.
     */
    @NotNull
    public static DrawableColor ofFloats(float red, float green, float blue, float alpha) {
        return new DrawableColor(ARGB.color(toChannel(alpha), toChannel(red), toChannel(green), toChannel(blue)));
    }

    @NotNull
    public static DrawableColor of(@NotNull Color color) {
        return new DrawableColor(color.getRGB());
    }

    /**
     * All values go from 0 to 1. The hue is a circle, so 1.25 is the same as 0.25.
     */
    @NotNull
    public static DrawableColor ofHsb(float hue, float saturation, float brightness) {
        return new DrawableColor(Mth.hsvToArgb(hue - (float)Math.floor(hue), Math.clamp(saturation, 0.0F, 1.0F), Math.clamp(brightness, 0.0F, 1.0F), 255));
    }

    /**
     * Understands {@code #RRGGBB}, {@code #RRGGBBAA}, {@code #RGB}, {@code #RGBA} and the basic color names of HTML, like {@code red} or {@code transparent}.
     * The {@code #} is optional, and upper case and spaces don't matter.
     *
     * @return NULL if the text is no color
     */
    @Nullable
    public static DrawableColor parse(@NotNull String text) {
        String name = text.strip();
        DrawableColor named = HTML_COLORS.get(name.toLowerCase(Locale.ROOT));
        return (named != null) ? named : parseHex(name);
    }

    /**
     * Same as {@link #parse(String)}, but returns the fallback if the text is no color.
     */
    @NotNull
    public static DrawableColor parse(@NotNull String text, @NotNull DrawableColor fallback) {
        DrawableColor color = parse(text);
        return (color != null) ? color : Objects.requireNonNull(fallback);
    }

    @Nullable
    private static DrawableColor parseHex(@NotNull String text) {
        long digits = 0L;
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '#') || Character.isWhitespace(c)) continue;
            int digit = Character.digit(c, 16);
            if ((digit < 0) || (count == 8)) return null;
            digits = (digits << 4) | digit;
            count++;
        }
        int hex = (int)digits;
        return switch (count) {
            case 3 -> of(((hex >> 8) & 0xF) * 17, ((hex >> 4) & 0xF) * 17, (hex & 0xF) * 17);
            case 4 -> of(((hex >> 12) & 0xF) * 17, ((hex >> 8) & 0xF) * 17, ((hex >> 4) & 0xF) * 17, (hex & 0xF) * 17);
            case 6 -> ofRgb(hex);
            // The text has the alpha channel at its end, the integer at its start
            case 8 -> new DrawableColor(Integer.rotateRight(hex, 8));
            default -> null;
        };
    }

    public int red() {
        return ARGB.red(this.argb);
    }

    public int green() {
        return ARGB.green(this.argb);
    }

    public int blue() {
        return ARGB.blue(this.argb);
    }

    public int alpha() {
        return ARGB.alpha(this.argb);
    }

    /** From 0 to 1, like shaders need it. */
    public float redFloat() {
        return this.red() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float greenFloat() {
        return this.green() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float blueFloat() {
        return this.blue() / 255.0F;
    }

    /** From 0 to 1, like shaders need it. */
    public float alphaFloat() {
        return this.alpha() / 255.0F;
    }

    /** From 0 to 1, without reaching 1. Colors without saturation have the hue 0. */
    public float hue() {
        int red = this.red();
        int green = this.green();
        int blue = this.blue();
        int max = Math.max(red, Math.max(green, blue));
        float range = max - Math.min(red, Math.min(green, blue));
        if (range == 0.0F) return 0.0F;
        float sector;
        if (max == red) {
            sector = (green - blue) / range;
        } else if (max == green) {
            sector = 2.0F + ((blue - red) / range);
        } else {
            sector = 4.0F + ((red - green) / range);
        }
        return ((sector < 0.0F) ? (sector + 6.0F) : sector) / 6.0F;
    }

    /** From 0 to 1. */
    public float saturation() {
        int max = Math.max(this.red(), Math.max(this.green(), this.blue()));
        int min = Math.min(this.red(), Math.min(this.green(), this.blue()));
        return (max == 0) ? 0.0F : ((max - min) / (float)max);
    }

    /** From 0 to 1. */
    public float brightness() {
        return Math.max(this.red(), Math.max(this.green(), this.blue())) / 255.0F;
    }

    public boolean isOpaque() {
        return this.alpha() == 255;
    }

    public boolean isInvisible() {
        return this.alpha() == 0;
    }

    /**
     * Replaces the alpha channel.
     *
     * @param alpha from 0 to 255
     */
    @NotNull
    public DrawableColor withAlpha(int alpha) {
        return this.replaceBy(withAlpha(this.argb, alpha));
    }

    /**
     * Replaces the alpha channel.
     *
     * @param opacity from 0 to 1
     */
    @NotNull
    public DrawableColor withOpacity(float opacity) {
        return this.replaceBy(withOpacity(this.argb, opacity));
    }

    /**
     * Makes the color more transparent, but keeps the transparency it already has.
     *
     * @param opacity from 0 to 1
     */
    @NotNull
    public DrawableColor multiplyOpacity(float opacity) {
        return this.replaceBy(multiplyOpacity(this.argb, opacity));
    }

    /**
     * Multiplies all channels, which is how a texture gets tinted.
     */
    @NotNull
    public DrawableColor multiply(@NotNull DrawableColor other) {
        return this.replaceBy(ARGB.multiply(this.argb, other.argb));
    }

    /**
     * Mixes all channels with the ones of the other color.
     *
     * @param progress 0 is this color, 1 is the other one
     */
    @NotNull
    public DrawableColor blend(@NotNull DrawableColor other, float progress) {
        return this.replaceBy(ARGB.srgbLerp(Math.clamp(progress, 0.0F, 1.0F), this.argb, other.argb));
    }

    /**
     * Draws the other color over this one, so a transparent color on top only covers a part of this one.
     */
    @NotNull
    public DrawableColor overlay(@NotNull DrawableColor top) {
        return this.replaceBy(ARGB.alphaBlend(this.argb, top.argb));
    }

    /**
     * The color as {@code #RRGGBBAA}, which {@link #parse(String)} turns back into exactly the same color.
     */
    @NotNull
    public String toHex() {
        char[] hex = new char[9];
        hex[0] = '#';
        int rgba = Integer.rotateLeft(this.argb, 8);
        for (int i = 8; i > 0; i--) {
            hex[i] = Character.toUpperCase(Character.forDigit(rgba & 0xF, 16));
            rgba >>>= 4;
        }
        return new String(hex);
    }

    @NotNull
    public Color toAwtColor() {
        return new Color(this.argb, true);
    }

    @Override
    @NotNull
    public String toString() {
        return this.toHex();
    }

    /**
     * Replaces the alpha channel of the ARGB color.
     *
     * @param alpha from 0 to 255
     */
    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (clampChannel(alpha) << 24);
    }

    /**
     * Replaces the alpha channel of the ARGB color.
     *
     * @param opacity from 0 to 1
     */
    public static int withOpacity(int argb, float opacity) {
        return (argb & 0x00FFFFFF) | (toChannel(opacity) << 24);
    }

    /**
     * Makes the ARGB color more transparent, but keeps the transparency it already has.
     *
     * @param opacity from 0 to 1
     */
    public static int multiplyOpacity(int argb, float opacity) {
        if (opacity >= 1.0F) return argb;
        return (argb & 0x00FFFFFF) | ((int)((argb >>> 24) * Math.max(0.0F, opacity)) << 24);
    }

    @NotNull
    private DrawableColor replaceBy(int argb) {
        return (argb == this.argb) ? this : new DrawableColor(argb);
    }

    private static int clampChannel(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static int toChannel(float value) {
        return clampChannel((int)(value * 255.0F));
    }

}
